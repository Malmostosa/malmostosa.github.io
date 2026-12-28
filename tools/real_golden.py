"""Python's numbers on the owner's real export, for the Kotlin check RealExportCheck (written to android/build/, never
committed). Usage: python3 tools/real_golden.py [export_dir]
Then: REAL_EXPORT=<zip> REAL_GOLDEN=android/build/real_golden.json ./gradlew testDebugUnitTest --tests '*RealExportCheck*'"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
import importer  # noqa: E402

d = importer.load_export(Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "export")
a = d["analytics"]
out = {
    "threads": d["counts"]["threads"], "contacts": len(d["contacts"]),
    "totals": a["totals"], "funnel": a["funnel"], "best": a["reply_speed"]["best"],
    "interest": a["interest"], "interest_count": a["interest_count"], "verdicts": d["verdicts"],
    "gender": {c["id"]: [c["gender"]["guess"], c["gender"]["source"], c["gender"]["f"], c["gender"]["m"]] for c in d["contacts"]},
}
(ROOT / "android/build/real_golden.json").write_text(json.dumps(out, ensure_ascii=False))
print("threads", out["threads"], "contacts", out["contacts"], "interest", out["interest_count"])
