"""Builds the synthetic export the Android app uses as demo data and as its test fixture,
plus the numbers the Python reference computes on it.

Writes:
  android/app/src/main/assets/demo_export.zip   demo data shown while no real export is imported
  android/app/src/test/resources/fixture.zip    same file, for the unit tests
  android/app/src/test/resources/golden.json    importer.py + analytics.py output on it

Time is pinned (NOW) and the zone is Europe/Rome, so the Kotlin tests can reproduce it exactly.
"""
import json
import os
import sys
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
NOW = 1_798_110_000.0  # 2026-12-24, fixed
os.environ["TZ"] = "Europe/Rome"
time.tzset()
time.time = lambda: NOW
sys.path.insert(0, str(ROOT))

import demo  # noqa: E402
import importer  # noqa: E402


def mojibake(x):
    """Instagram writes UTF-8 bytes as latin-1 escapes; reproduce that so the fix is exercised."""
    if isinstance(x, str):
        return x.encode("utf-8").decode("latin-1")
    if isinstance(x, list):
        return [mojibake(v) for v in x]
    if isinstance(x, dict):
        return {k: mojibake(v) for k, v in x.items()}
    return x


files = demo.files()
assets = ROOT / "android/app/src/main/assets"
res = ROOT / "android/app/src/test/resources"
assets.mkdir(parents=True, exist_ok=True)
res.mkdir(parents=True, exist_ok=True)
zpath = res / "fixture.zip"
with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
    for path, data in files:
        z.writestr(path, json.dumps(mojibake(data)))
(assets / "demo_export.zip").write_bytes(zpath.read_bytes())

tmp = ROOT / "android/build/fixture_dir"
tmp.mkdir(parents=True, exist_ok=True)
for f in tmp.iterdir():
    f.unlink()
(tmp / "fixture.zip").write_bytes(zpath.read_bytes())
d = importer.load_export(tmp)
# analytics on the chats that count by default (the ones guessed as a woman), for the filter
from analytics import chat_analytics  # noqa: E402
keep = {c["id"] for c in d["contacts"] if c["gender"]["guess"] == "f"}
d["analytics_marked"] = chat_analytics({k: t for k, t in d["threads"].items() if k in keep}, d["me"], d["export_end"])
d.pop("threads")
d["now_ms"] = int(NOW * 1000)
(res / "golden.json").write_text(json.dumps(d, ensure_ascii=False, indent=1))
print(zpath, zpath.stat().st_size, "bytes;", d["counts"])

# ---- incremental imports: the same made-up exports tests/test_merge.py uses, as zips, plus Python's result ----
sys.path.insert(0, str(ROOT / "tests"))
import merge  # noqa: E402
from incremental_fixture import export_a, export_b, export_c, export_html  # noqa: E402

INCR_NOW = 1_770_000_000_000
DAY_MS = 86_400_000
store = merge.empty()
steps = []
for i, (name, files) in enumerate([("incr_a", export_a()), ("incr_b", export_b()), ("incr_c", export_c()), ("incr_d", export_html())]):
    with zipfile.ZipFile(res / f"{name}.zip", "w", zipfile.ZIP_DEFLATED) as z:
        for path, data in files:
            z.writestr(path, data if isinstance(data, str) else json.dumps(data))
    report = merge.merge(store, importer.read_raw(files), [name], INCR_NOW + i * DAY_MS)
    out = importer.compute(store, INCR_NOW + i * DAY_MS)
    steps.append({
        "report": {k: report[k] for k in ("new_messages", "new_chats", "chats", "follow")} | {"renamed_chats": len(report["renamed_chats"])},
        "me": out["me"], "counts": out["counts"],
        "contacts": [{"id": c["id"], "name": c["name"], "handle": c["handle"], "messages": c["messages"], "my_turns": c["my_turns"],
                      "aliases": [[a["name"], a["handle"]] for a in c["aliases"]]} for c in out["contacts"]],
        "follow_changes": out["follow_changes"],
    })
(res / "incr_golden.json").write_text(json.dumps({"now": INCR_NOW, "day": DAY_MS, "steps": steps}, ensure_ascii=False, indent=1))
print("incremental fixtures:", [s["report"] for s in steps])

