"""Device-key sign-in, short-lived access tokens, and the role table.

A device proves itself by signing a server challenge with the private key that lives in its Android Keystore
(ECDSA P-256, SHA-256, DER signature, hex encoded). The 6-digit pairing code used between two phones is a local
pairing aid and is never accepted here. No shared secret and no admin credential is ever placed in the app.
"""
from __future__ import annotations

import base64
import hashlib
import hmac
import re
import secrets
import time
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from enum import Enum
from uuid import UUID

import jwt
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import load_der_public_key

ISSUER = "aarogyamitra-sync"
AUDIENCE = "aarogyamitra-app"
AUTH_CONTEXT = b"AAROGYAMITRA-AUTH-V1|"
ENROL_CONTEXT = b"AAROGYAMITRA-ENROL-V1|"

DEVICE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{6,64}$")


class Role(str, Enum):
    ASHA = "ASHA"
    ANM = "ANM"


class Permission(str, Enum):
    """The same table as the phones' RolePolicy, so the cloud never allows what two paired phones would refuse."""

    CREATE_REFERRAL = "CREATE_REFERRAL"
    SEND_HOUSEHOLD_UPDATE = "SEND_HOUSEHOLD_UPDATE"
    ACK_REFERRAL = "ACK_REFERRAL"
    REVIEW_REFERRAL = "REVIEW_REFERRAL"
    REVIEW_CONFLICT = "REVIEW_CONFLICT"
    EDIT_OWN_RECORDS = "EDIT_OWN_RECORDS"
    EDIT_OTHERS_RECORDS = "EDIT_OTHERS_RECORDS"
    RAISE_EMERGENCY = "RAISE_EMERGENCY"
    READ_ORG_EMERGENCIES = "READ_ORG_EMERGENCIES"


ROLE_PERMISSIONS: dict[Role, frozenset[Permission]] = {
    Role.ASHA: frozenset({Permission.CREATE_REFERRAL, Permission.SEND_HOUSEHOLD_UPDATE, Permission.EDIT_OWN_RECORDS, Permission.RAISE_EMERGENCY}),
    Role.ANM: frozenset({
        Permission.ACK_REFERRAL, Permission.REVIEW_REFERRAL, Permission.REVIEW_CONFLICT, Permission.SEND_HOUSEHOLD_UPDATE,
        Permission.EDIT_OWN_RECORDS, Permission.RAISE_EMERGENCY, Permission.READ_ORG_EMERGENCIES,
    }),
}


def can(role: Role, permission: Permission) -> bool:
    return permission in ROLE_PERMISSIONS.get(role, frozenset())


@dataclass(frozen=True)
class Principal:
    """Who is calling, taken from a verified token and re-checked against the database on every request."""

    worker_id: UUID
    org_id: UUID
    role: Role
    worker_code: str
    device_id: str


# ---- one-time enrolment codes -------------------------------------------------------------------------------------

def new_enrolment_code() -> str:
    alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  # no 0/O/1/I
    raw = "".join(secrets.choice(alphabet) for _ in range(12))
    return f"{raw[:4]}-{raw[4:8]}-{raw[8:]}"


def normalise_code(code: str) -> str:
    return re.sub(r"[^A-Za-z0-9]", "", code).upper()


def hash_code(code: str) -> str:
    return hashlib.sha256(normalise_code(code).encode()).hexdigest()


# ---- device challenge / signature ---------------------------------------------------------------------------------

def make_challenge(secret: str, device_id: str, now: float | None = None) -> str:
    ts = int(now if now is not None else time.time())
    body = f"{secrets.token_urlsafe(16)}.{ts}"
    mac = hmac.new(secret.encode(), f"{device_id}|{body}".encode(), hashlib.sha256).hexdigest()
    return f"{body}.{mac}"


def check_challenge(secret: str, device_id: str, challenge: str, ttl_seconds: int, now: float | None = None) -> bool:
    parts = challenge.split(".")
    if len(parts) != 3:
        return False
    nonce, ts, mac = parts
    try:
        issued = int(ts)
    except ValueError:
        return False
    expected = hmac.new(secret.encode(), f"{device_id}|{nonce}.{ts}".encode(), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, mac):
        return False
    current = now if now is not None else time.time()
    return 0 <= current - issued <= ttl_seconds


def auth_message(device_id: str, challenge: str) -> bytes:
    return AUTH_CONTEXT + f"{device_id}|{challenge}".encode()


def enrol_message(device_id: str, public_key_hex: str, code: str) -> bytes:
    return ENROL_CONTEXT + f"{device_id}|{public_key_hex}|{normalise_code(code)}".encode()


def verify_device_signature(public_key_hex: str, message: bytes, signature_hex: str) -> bool:
    """True only for a valid ECDSA P-256 / SHA-256 signature by the key whose X.509 DER encoding (hex) is given."""
    try:
        key = load_der_public_key(bytes.fromhex(public_key_hex))
        if not isinstance(key, ec.EllipticCurvePublicKey) or not isinstance(key.curve, ec.SECP256R1):
            return False
        key.verify(bytes.fromhex(signature_hex), message, ec.ECDSA(hashes.SHA256()))
        return True
    except (ValueError, InvalidSignature, TypeError):
        return False


# ---- access tokens ------------------------------------------------------------------------------------------------

def issue_token(secret: str, principal: Principal, minutes: int) -> tuple[str, int]:
    now = datetime.now(timezone.utc)
    claims = {
        "iss": ISSUER, "aud": AUDIENCE, "iat": now, "exp": now + timedelta(minutes=minutes), "jti": secrets.token_hex(8),
        "sub": str(principal.worker_id), "org": str(principal.org_id), "role": principal.role.value,
        "wc": principal.worker_code, "dev": principal.device_id,
    }
    return jwt.encode(claims, secret, algorithm="HS256"), minutes * 60


def decode_token(secret: str, token: str) -> Principal:
    claims = jwt.decode(token, secret, algorithms=["HS256"], issuer=ISSUER, audience=AUDIENCE,
                        options={"require": ["exp", "iat", "sub", "org", "role", "dev"]})
    return Principal(UUID(claims["sub"]), UUID(claims["org"]), Role(claims["role"]), claims.get("wc", ""), claims["dev"])


def constant_time_equals(a: str, b: str) -> bool:
    return hmac.compare_digest(a.encode(), b.encode())


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()
