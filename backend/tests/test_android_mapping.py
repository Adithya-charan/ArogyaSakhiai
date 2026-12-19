"""Guards the Android exporter (app/.../shift/ShiftExporter.kt) against the hub's strict payload models: every key the phone
emits for a record type must be a field of the hub's model, and every required field must be emitted."""
import re
from pathlib import Path
import pytest
from app.schemas.sync import PAYLOADS

SRC = Path(__file__).resolve().parents[2] / "app/src/main/kotlin/com/hc05/companion/shift/ShiftExporter.kt"
pytestmark = pytest.mark.skipif(not SRC.exists(), reason="Android sources not present")

# the Kotlin `add("TYPE", id, linkedMapOf(...))` block for each type, up to the next `for (`
def keys(entity_type: str) -> set[str]:
    text = SRC.read_text(encoding="utf-8")
    m = re.search(r'add\("%s",.*?(?=\n        for \(|\n        val s =)' % entity_type, text, re.S)
    assert m, entity_type
    return set(re.findall(r'"([a-z_]+)" to', m.group(0)))


@pytest.mark.parametrize("etype", ["HOUSEHOLD", "HOUSEHOLD_MEMBER", "VISIT", "APPOINTMENT", "REFERRAL"])
def test_phone_keys_match_hub_model(etype):
    model = PAYLOADS[etype]
    fields = set(model.model_fields)
    sent = keys(etype)
    required = {n for n, f in model.model_fields.items() if f.is_required()}
    assert sent <= fields, f"phone sends keys the hub rejects: {sent - fields}"
    assert required <= sent, f"phone omits required fields: {required - sent}"
