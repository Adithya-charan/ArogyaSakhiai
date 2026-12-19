"""Build the official H5 ZIP: README.md, submission/, FULL_CODE/, .gitignore.   python tools/package_h5.py"""
import subprocess, sys, zipfile
from pathlib import Path

root = Path(__file__).resolve().parent.parent
out = root / "dist" / "AarogyaMitra_H5_Official.zip"
keep_dirs = {"app", "core", "h5", "docs", "tests", "tools", "gradle", "eval"}
keep_files = {"build.gradle.kts", "settings.gradle.kts", "gradle.properties", "gradlew", "gradlew.bat", "DESIGN.md",
              "AI_INTEGRATION.md", "OFFICIAL_H5_AUDIT.md", "OFFICIAL_H5_FINAL_REPORT.md", "OFFICIAL_H5_EMERGENCY_REPORT.md"}
bad_parts = {"build", "__pycache__", ".pytest_cache", ".gradle", ".venv", "node_modules", "models", "h5_data"}
bad_suffix = {".apk", ".aab", ".jks", ".keystore", ".zip", ".onnx", ".gguf", ".litertlm", ".pyc", ".env", ".db"}
listed = subprocess.run(["git", "ls-files", "-co", "--exclude-standard", "-z"], cwd=root, capture_output=True, check=True).stdout
files = []
for rel in sorted(listed.decode("utf-8").split("\0")):
    p = root / rel
    if not rel or not p.is_file():
        continue
    parts = Path(rel).parts
    if not ((len(parts) == 1 and rel in keep_files) or (len(parts) > 1 and parts[0] in keep_dirs)):
        continue
    if bad_parts & set(parts) or p.suffix.lower() in bad_suffix or p.name in {"local.properties", "golden_answers_full.json", ".env"}:
        continue
    if p.stat().st_size > 5_000_000:
        print("skipped (over 5 MB):", rel); continue
    files.append(rel)
ignore = "data/\nh5_data/\nmodels/\n.env\n.venv/\nnode_modules/\nbuild/\n__pycache__/\n*.apk\nlocal.properties\n!submission/\n!submission/*\n"
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    z.write(root / "docs" / "H5_SUBMISSION_README.md", "README.md")
    z.writestr(".gitignore", ignore)
    for n in ("H5_answers.jsonl", "H5_visit_list.csv", "H5_footprint.json"):
        z.write(root / "submission" / n, f"submission/{n}")
    for rel in files:
        z.write(root / rel, "FULL_CODE/" + rel.replace("\\", "/"))
print(out, len(files) + 5, "files,", round(out.stat().st_size / 1e6, 2), "MB")
