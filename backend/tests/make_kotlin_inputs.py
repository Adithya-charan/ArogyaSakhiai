"""Step 1 of the Kotlin<->Python check: python -m tests.make_kotlin_inputs <dir>. Writes the hub key, identity and a signed ack for Kotlin."""
import json, os, sys, tempfile
from pathlib import Path
from types import SimpleNamespace
d = Path(sys.argv[1]); d.mkdir(parents=True, exist_ok=True)
os.environ["HUB_KEY_PATH"] = str(d / "hub_key.pem")
os.environ.setdefault("JWT_SECRET", "unit-test-secret-unit-test-secret-0123456789")
from app.services.shift_package import acknowledgement, hub_public_hex, load_hub_key
key = load_hub_key()
sub = SimpleNamespace(package_id="PKG-X1", checksum="ab" * 32, status="ACCEPTED", ops_applied=1, ops_duplicate=0, ops_conflict=0, ops_rejected=0)
(d / "ack.json").write_text(json.dumps(acknowledgement(sub, key)))
(d / "inputs.json").write_text(json.dumps({"hub_public_hex": hub_public_hex(key), "org": "ORG-ONE", "worker": "ASHA-01", "device_id": "dev-kotlin01", "ack_json": "ack.json"}))
print("ok")
