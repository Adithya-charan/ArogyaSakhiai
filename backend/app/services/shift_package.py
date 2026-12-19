"""Sealed end-of-shift packages (`.amshift`), independent of how the file travels (USB, SD card, Wi-Fi, Bluetooth).

Package = JSON { header, sealed, signature }
  header   : format version, package id, org code, worker code, device id, hub fingerprint, ephemeral public key, created_at.
  sealed   : AES-256-GCM(key = HKDF-SHA256(ECDH(ephemeral, hub public key))), the header is the authenticated data. Plaintext is
             JSON { shift_id, shift_date, ops[], checksum } so nothing about a patient is readable without the hub's private key.
  signature: ECDSA-P256 over header || sealed by the phone's enrolled device key (proves which phone made it).
Same primitives as the phones' core/p2p Crypto (ECDH P-256, HKDF-SHA256, AES-256-GCM, ECDSA). Filenames carry only a random id.

Import is idempotent: the package id is recorded, so the same file imported twice returns the first acknowledgement and changes
nothing. Operations go through the same `apply_operation` as live sync, so validation, ownership checks, op-id de-duplication and
conflict preservation are not re-implemented here.
"""
from __future__ import annotations

import base64
import hashlib
import json
import os
import secrets
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from cryptography.exceptions import InvalidSignature, InvalidTag
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from pydantic import ValidationError
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.security import Principal, Role
from app.database.base import utcnow
from app.models import AuditLog, Device, Organisation, ShiftSubmission, Worker
from app.schemas.sync import SyncOp
from app.services.sync_service import apply_operation

FORMAT_VERSION = 1
MAX_PACKAGE_BYTES = 8 * 1024 * 1024
MAX_OPS = 2000
_INFO = b"AAROGYAMITRA-SHIFT-V1"


class PackageRejected(Exception):
    def __init__(self, message: str, code: str = "REJECTED"):
        super().__init__(message)
        self.code = code


def _b64(b: bytes) -> str:
    return base64.b64encode(b).decode()


def _unb64(s: str) -> bytes:
    return base64.b64decode(s.encode(), validate=True)


def _canonical(obj: Any) -> bytes:
    return json.dumps(obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode()


def _der(pub: ec.EllipticCurvePublicKey) -> bytes:
    return pub.public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)


def fingerprint(pub: ec.EllipticCurvePublicKey) -> str:
    return hashlib.sha256(_der(pub)).hexdigest()


# ---- the hub's key -----------------------------------------------------------------------------------------------

def load_hub_key() -> ec.EllipticCurvePrivateKey:
    path = Path(get_settings().hub_key_path)
    if path.exists():
        return serialization.load_pem_private_key(path.read_bytes(), password=None)  # type: ignore[return-value]
    path.parent.mkdir(parents=True, exist_ok=True)
    key = ec.generate_private_key(ec.SECP256R1())
    path.write_bytes(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    try:
        os.chmod(path, 0o600)
    except OSError:
        pass
    return key


def hub_public_hex(key: ec.EllipticCurvePrivateKey | None = None) -> str:
    return _der((key or load_hub_key()).public_key()).hex()


def _derive(shared: bytes, salt: bytes) -> bytes:
    return HKDF(algorithm=hashes.SHA256(), length=32, salt=salt, info=_INFO).derive(shared)


# ---- building a package (used by tests and by tooling; the phone does the same in Kotlin) -------------------------

def build_package(*, hub_public_der_hex: str, device_key: ec.EllipticCurvePrivateKey, device_id: str, org_code: str, worker_code: str,
                  shift_id: str, shift_date: str, ops: list[dict[str, Any]], package_id: str | None = None,
                  created_at: datetime | None = None) -> bytes:
    hub_pub = serialization.load_der_public_key(bytes.fromhex(hub_public_der_hex))
    eph = ec.generate_private_key(ec.SECP256R1())
    salt = secrets.token_bytes(16)
    header = {"v": FORMAT_VERSION, "package_id": package_id or "PKG-" + secrets.token_hex(12), "org": org_code, "worker": worker_code,
              "device": device_id, "hub_fp": fingerprint(hub_pub),  # type: ignore[arg-type]
              "eph": _der(eph.public_key()).hex(), "salt": salt.hex(),
              "created_at": (created_at or datetime.now(timezone.utc)).isoformat().replace("+00:00", "Z")}
    body = {"shift_id": shift_id, "shift_date": shift_date, "ops": ops}
    body["checksum"] = hashlib.sha256(_canonical({k: body[k] for k in ("shift_id", "shift_date", "ops")})).hexdigest()
    key = _derive(eph.exchange(ec.ECDH(), hub_pub), salt)  # type: ignore[arg-type]
    nonce = secrets.token_bytes(12)
    aad = _canonical(header)
    sealed = nonce + AESGCM(key).encrypt(nonce, _canonical(body), aad)
    signature = device_key.sign(aad + sealed, ec.ECDSA(hashes.SHA256()))
    return _canonical({"header": header, "sealed": _b64(sealed), "signature": signature.hex()})


# ---- importing ----------------------------------------------------------------------------------------------------

@dataclass
class ImportResult:
    submission: ShiftSubmission
    duplicate_package: bool
    results: list[dict[str, Any]]


def _audit(db: Session, org_id, actor, action: str, subject: str, detail: dict[str, Any]) -> None:
    db.add(AuditLog(org_id=org_id, actor_worker_id=actor, action=action, subject=subject, detail=detail))


def _open(raw: bytes, hub_key: ec.EllipticCurvePrivateKey) -> tuple[dict[str, Any], dict[str, Any], bytes, bytes]:
    if len(raw) > MAX_PACKAGE_BYTES:
        raise PackageRejected("package is too large", "TOO_LARGE")
    try:
        doc = json.loads(raw)
        header, sealed, signature = doc["header"], _unb64(doc["sealed"]), bytes.fromhex(doc["signature"])
        if not isinstance(header, dict) or set(doc) != {"header", "sealed", "signature"}:
            raise ValueError
    except (ValueError, KeyError, TypeError):
        raise PackageRejected("not a shift package", "MALFORMED") from None
    if header.get("v") != FORMAT_VERSION:
        raise PackageRejected("unsupported package version", "VERSION")
    for k in ("package_id", "org", "worker", "device", "hub_fp", "eph", "salt", "created_at"):
        if not isinstance(header.get(k), str):
            raise PackageRejected("package header is incomplete", "MALFORMED")
    if header["hub_fp"] != fingerprint(hub_key.public_key()):
        raise PackageRejected("this package was prepared for a different hub", "WRONG_HUB")
    return header, doc, sealed, signature


def import_package(db: Session, importer: Principal, raw: bytes) -> ImportResult:
    hub_key = load_hub_key()
    header, _, sealed, signature = _open(raw, hub_key)
    aad = _canonical(header)

    # 1. who made it: an enrolled, active phone of the importing organisation
    device = db.scalar(select(Device).where(Device.device_id == header["device"]))
    if device is None or device.revoked_at is not None:
        raise PackageRejected("the sending phone is not enrolled or has been revoked", "UNKNOWN_DEVICE")
    worker = db.get(Worker, device.worker_id)
    org = db.get(Organisation, importer.org_id)
    if worker is None or worker.status != "ACTIVE" or worker.deleted_at is not None or org is None:
        raise PackageRejected("the sending worker is not active", "UNKNOWN_DEVICE")
    if worker.org_id != importer.org_id or header["org"] != org.code or header["worker"] != worker.worker_code:
        raise PackageRejected("this package belongs to a different mandal or worker", "WRONG_MANDAL")
    if importer.role is Role.ASHA and importer.worker_id != worker.id:
        raise PackageRejected("an ASHA can import only her own package", "FORBIDDEN")
    try:
        device_pub = serialization.load_der_public_key(bytes.fromhex(device.public_key_hex))
        device_pub.verify(signature, aad + sealed, ec.ECDSA(hashes.SHA256()))  # type: ignore[union-attr]
    except (InvalidSignature, ValueError):
        raise PackageRejected("the package signature does not match the sending phone", "BAD_SIGNATURE") from None

    # 2. replay: a package already imported returns its first outcome and changes nothing
    existing = db.scalar(select(ShiftSubmission).where(ShiftSubmission.org_id == importer.org_id,
                                                       ShiftSubmission.package_id == header["package_id"]))
    if existing is not None:
        return ImportResult(existing, True, [])

    # 3. decrypt and check the content
    try:
        shared = hub_key.exchange(ec.ECDH(), serialization.load_der_public_key(bytes.fromhex(header["eph"])))  # type: ignore[arg-type]
        plain = AESGCM(_derive(shared, bytes.fromhex(header["salt"]))).decrypt(sealed[:12], sealed[12:], aad)
        body = json.loads(plain)
    except (InvalidTag, ValueError, KeyError):
        raise PackageRejected("the package is damaged or was changed in transit", "TAMPERED") from None
    ops_raw = body.get("ops")
    if not isinstance(ops_raw, list) or not ops_raw or len(ops_raw) > MAX_OPS:
        raise PackageRejected("the package carries no valid records", "MALFORMED")
    expected = hashlib.sha256(_canonical({k: body.get(k) for k in ("shift_id", "shift_date", "ops")})).hexdigest()
    if body.get("checksum") != expected:
        raise PackageRejected("the package checksum does not match its content", "TAMPERED")
    shift_id, shift_date = str(body.get("shift_id", "")), str(body.get("shift_date", ""))
    try:
        datetime.strptime(shift_date, "%Y-%m-%d")
    except ValueError:
        raise PackageRejected("the shift date is not valid", "MALFORMED") from None
    if not (3 <= len(shift_id) <= 64):
        raise PackageRejected("the shift id is not valid", "MALFORMED")
    try:
        ops = [SyncOp.model_validate(o) for o in ops_raw]
    except ValidationError:
        raise PackageRejected("a record in the package has an invalid shape", "MALFORMED") from None

    # 4. apply each record as the ASHA (ownership rules are the ASHA's, not the importing ANM's)
    owner = Principal(worker_id=worker.id, org_id=worker.org_id, role=Role(worker.role), worker_code=worker.worker_code, device_id=device.device_id)
    results: list[dict[str, Any]] = []
    counts = {"APPLIED": 0, "DUPLICATE": 0, "CONFLICT": 0, "REJECTED": 0, "DEFERRED": 0}
    households: set[str] = set()
    for op in ops:
        res, _ = apply_operation(db, owner, device.device_id, op)
        counts[res.status] = counts.get(res.status, 0) + 1
        results.append(res.model_dump(mode="json"))
        households.add(op.entity_id if op.entity_type == "HOUSEHOLD" else str(op.payload.get("household_local_id", "")))
    households.discard("")
    bad = counts["REJECTED"] + counts["DEFERRED"]
    status = "REJECTED" if bad == len(ops) else ("PARTIAL" if bad or counts["CONFLICT"] else "ACCEPTED")
    sub = ShiftSubmission(org_id=importer.org_id, worker_id=worker.id, package_id=header["package_id"], shift_id=shift_id, shift_date=shift_date,
                          device_id=device.device_id, checksum=body["checksum"], status=status, ops_total=len(ops),
                          ops_applied=counts["APPLIED"], ops_duplicate=counts["DUPLICATE"], ops_conflict=counts["CONFLICT"],
                          ops_rejected=bad, households_touched=len(households), imported_by_worker_id=importer.worker_id)
    db.add(sub)
    _audit(db, importer.org_id, importer.worker_id, "SHIFT_IMPORT", header["package_id"],
           {"worker": worker.worker_code, "status": status, "ops": len(ops), "conflicts": counts["CONFLICT"]})
    try:
        db.commit()
    except IntegrityError:
        # a concurrent import of the same package committed first: report that one, add nothing
        db.rollback()
        winner = db.scalar(select(ShiftSubmission).where(ShiftSubmission.org_id == importer.org_id,
                                                         ShiftSubmission.package_id == header["package_id"]))
        if winner is None:
            raise
        return ImportResult(winner, True, [])
    return ImportResult(sub, False, results)


def acknowledgement(sub: ShiftSubmission, hub_key: ec.EllipticCurvePrivateKey | None = None) -> dict[str, Any]:
    """What the ASHA phone needs before it may mark the package ACCEPTED: signed by the hub, bound to the package checksum."""
    key = hub_key or load_hub_key()
    body = {"package_id": sub.package_id, "checksum": sub.checksum, "status": sub.status, "applied": sub.ops_applied,
            "duplicate": sub.ops_duplicate, "conflict": sub.ops_conflict, "rejected": sub.ops_rejected}
    return {**body, "signature": key.sign(_canonical(body), ec.ECDSA(hashes.SHA256())).hex(), "hub_fp": fingerprint(key.public_key())}


def review_receipt(sub: ShiftSubmission, hub_key: ec.EllipticCurvePrivateKey | None = None) -> dict[str, Any]:
    """The hub's signed statement of what the ANM did with a package (reverse channel, hub -> ASHA phone)."""
    key = hub_key or load_hub_key()
    body = {"package_id": sub.package_id, "checksum": sub.checksum, "status": sub.status, "review_status": sub.review_status,
            "note": sub.review_note or "", "reviewed_at": sub.reviewed_at.isoformat() if sub.reviewed_at else "", "issued_at": utcnow().isoformat()}
    return {**body, "signature": key.sign(_canonical(body), ec.ECDSA(hashes.SHA256())).hex(), "hub_fp": fingerprint(key.public_key())}


def verify_acknowledgement(ack: dict[str, Any], hub_public_der_hex: str) -> bool:
    body = {k: v for k, v in ack.items() if k not in ("signature", "hub_fp")}
    try:
        serialization.load_der_public_key(bytes.fromhex(hub_public_der_hex)).verify(  # type: ignore[union-attr]
            bytes.fromhex(ack["signature"]), _canonical(body), ec.ECDSA(hashes.SHA256()))
        return True
    except (InvalidSignature, ValueError, KeyError):
        return False
