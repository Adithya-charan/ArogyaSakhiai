"""Step 3: a package built by the Kotlin code (core/p2p ShiftPackage) must import into the Python hub. Skipped unless CROSSFIX_DIR has one."""
import json, os
from pathlib import Path
import pytest
from sqlalchemy import select
from app.models import Device, Household, ShiftSubmission

D = Path(os.environ.get("CROSSFIX_DIR", "-"))
pytestmark = pytest.mark.skipif(not (D / "package.amshift").exists(), reason="run the Kotlin ShiftPackageCrossTest first")


def test_kotlin_built_package_imports(client, make_phone, db, monkeypatch):
    from app.core import config
    monkeypatch.setenv("HUB_KEY_PATH", str(D / "hub_key.pem")); config.get_settings.cache_clear()
    inputs = json.loads((D / "inputs.json").read_text())
    asha = make_phone("ASHA", inputs["worker"])
    anm = make_phone("ANM", "ANM-01")
    dev = db.scalar(select(Device).where(Device.device_id == asha.device_id))
    dev.device_id, dev.public_key_hex = inputs["device_id"], (D / "device_public.hex").read_text().strip()   # the Kotlin phone's identity
    db.commit()
    raw = (D / "package.amshift").read_bytes()
    r = client.post("/v1/shifts/import", headers=anm.h, content=raw)
    assert r.status_code == 200, r.text
    ack = r.json()["acknowledgement"]
    pid, checksum = (D / "expected.txt").read_text().split("\n")
    assert ack["status"] == "ACCEPTED" and ack["applied"] == 1 and ack["package_id"] == pid and ack["checksum"] == checksum
    h = db.scalar(select(Household).where(Household.local_id == "SYN-K1"))
    assert h.head_name == "Synthetic Head Ünï" and h.landmark == 'near "school"' and h.notes == "synthetic\nline"
    again = client.post("/v1/shifts/import", headers=anm.h, content=raw).json()
    assert again["duplicate_package"]
