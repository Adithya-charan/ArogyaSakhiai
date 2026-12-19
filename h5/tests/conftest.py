import os, sys
from pathlib import Path
import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
DATA = Path(os.environ.get("H5_DATA", ROOT.parent / "h5_data" / "H5_Frontline_Health_Worker_Companion"))
if not (DATA / "data" / "protocols").exists():
    pytest.skip("hackathon dataset not found; set H5_DATA to the extracted folder", allow_module_level=True)


@pytest.fixture(scope="session")
def data(): return DATA / "data"


@pytest.fixture(scope="session")
def engine(data):
    from h5engine.pipeline import Engine
    return Engine(data / "protocols")
