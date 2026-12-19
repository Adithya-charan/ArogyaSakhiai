"""Create (or reuse) a synthetic demo mandal and issue one-time enrolment codes for two phones, straight through the hub's own models.
Same effect as POST /v1/admin/organisations + /v1/admin/enrolments, without needing the hub to be running.
    python -m tools.provision_demo [--org MANDAL-DEMO] [--asha ASHA-DEMO-1] [--anm ANM-DEMO-1]
Codes are printed once and are NOT written to any file."""
import argparse
from datetime import timedelta

from sqlalchemy import select

from app.core.config import get_settings
from app.core.security import hash_code, new_enrolment_code
from app.database.base import utcnow
from app.database.session import init_engine, session_scope
from app.models import EnrolmentCode, Organisation

ap = argparse.ArgumentParser(); ap.add_argument("--org", default="MANDAL-DEMO"); ap.add_argument("--asha", default="ASHA-DEMO-1"); ap.add_argument("--anm", default="ANM-DEMO-1")
a = ap.parse_args()
init_engine()
with session_scope() as db:
    org = db.scalar(select(Organisation).where(Organisation.code == a.org))
    if org is None:
        org = Organisation(code=a.org, name="Demo mandal (synthetic)"); db.add(org); db.flush(); print("created mandal", a.org)
    else:
        print("reusing mandal", a.org)
    for role, code_ in (("ASHA", a.asha), ("ANM", a.anm)):
        code = new_enrolment_code()
        db.add(EnrolmentCode(org_id=org.id, worker_code=code_, role=role, display_name=f"Synthetic {role}", code_hash=hash_code(code), expires_at=utcnow() + timedelta(hours=get_settings().enrolment_hours)))
        print(f"{role} {code_} one-time code: {code}")
    db.commit()
