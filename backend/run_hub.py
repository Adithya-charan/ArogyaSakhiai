"""Starts the ANM hub: FastAPI over HTTPS with a self-signed certificate that phones pin by fingerprint.

    python run_hub.py --host 0.0.0.0 --port 8443          (LAN; pair with the fingerprint printed below)
    python run_hub.py                                      (127.0.0.1 only)

Needs DATABASE_URL (local PostgreSQL), JWT_SECRET and ADMIN_API_KEY in the environment. Nothing here talks to a cloud service.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import ipaddress
import socket
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

DATA = Path(__file__).resolve().parent / "data"


def lan_ips() -> list[str]:
    ips = {"127.0.0.1"}
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ips.add(info[4][0])
    except OSError:
        pass
    return sorted(ips)


def ensure_certificate(extra_ips: list[str]) -> tuple[Path, Path, str]:
    DATA.mkdir(exist_ok=True)
    crt, key = DATA / "hub_tls.crt", DATA / "hub_tls.key"
    if not (crt.exists() and key.exists()):
        k = ec.generate_private_key(ec.SECP256R1())
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "AarogyaMitra ANM hub")])
        san = [x509.DNSName("localhost")] + [x509.IPAddress(ipaddress.ip_address(i)) for i in sorted(set(lan_ips() + extra_ips))]
        now = dt.datetime.now(dt.timezone.utc)
        cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(k.public_key()).serial_number(x509.random_serial_number())
                .not_valid_before(now - dt.timedelta(minutes=5)).not_valid_after(now + dt.timedelta(days=825))
                .add_extension(x509.SubjectAlternativeName(san), critical=False).sign(k, hashes.SHA256()))
        key.write_bytes(k.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
        crt.write_bytes(cert.public_bytes(serialization.Encoding.PEM))
    der = x509.load_pem_x509_certificate(crt.read_bytes()).public_bytes(serialization.Encoding.DER)
    return crt, key, hashlib.sha256(der).hexdigest()


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=8443)
    ap.add_argument("--http", action="store_true", help="plain http for local development only")
    a = ap.parse_args()
    import uvicorn
    from app.services.shift_package import fingerprint, load_hub_key
    hub_fp = fingerprint(load_hub_key().public_key())
    if a.http:
        print(f"hub (HTTP, development) http://{a.host}:{a.port}  hub-key fingerprint {hub_fp}", flush=True)
        uvicorn.run("app.main:app", host=a.host, port=a.port, log_level="warning")
    else:
        crt, key, fp = ensure_certificate([a.host] if a.host not in ("0.0.0.0", "::") else [])
        print(f"hub https://{a.host}:{a.port}  certificate sha256 {fp}  hub-key fingerprint {hub_fp}", flush=True)
        uvicorn.run("app.main:app", host=a.host, port=a.port, ssl_certfile=str(crt), ssl_keyfile=str(key), log_level="warning")
