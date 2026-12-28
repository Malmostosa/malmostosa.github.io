"""Malmostosa: local server. Serves web/ and the /api endpoints.

Put the Instagram export (one or more .zip files, or the extracted folder) in export/ and press
"Ricarica export". New exports are merged into data/store.json.gz, the history kept on this PC: a later
export can cover just the last month, and old zips can be deleted once imported.
With no history and nothing in export/, the app runs on a synthetic export (demo.py), `demo: true`.
Run with: python3 server.py, then open http://localhost:8765
"""
import gzip
import json
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import demo
from analytics import chat_analytics
import merge
from importer import compute, iter_source, parse, read_raw, sources

ROOT = Path(__file__).parent
WEB = ROOT / "web"
EXPORT = ROOT / "export"
STORE = ROOT / "data" / "store.json.gz"   # the merged history of every export imported
LINKS = ROOT / "links.json"     # chat id -> Instagram username chosen by hand ("" = none); stays on this PC
LABELS = ROOT / "labels.json"   # chat id -> counts in analytics (true/false), set by hand; stays on this PC
DEMO_REPLIES = json.loads((ROOT / "demo_data.json").read_text(encoding="utf-8"))["suggestions"]
PORT = 8765

state = {"data": None, "demo": True, "error": None}
lock = threading.Lock()


def load_store():
    return json.loads(gzip.decompress(STORE.read_bytes())) if STORE.exists() else merge.empty()


def save_store(store):
    STORE.parent.mkdir(exist_ok=True)
    tmp = STORE.with_suffix(".tmp")
    tmp.write_bytes(gzip.compress(json.dumps(store, ensure_ascii=False).encode()))
    tmp.replace(STORE)


def reload_export():
    """Imports what is new in export/ (all new zips together, as one export) and recomputes."""
    EXPORT.mkdir(exist_ok=True)
    with lock:
        state["error"] = None
        store = load_store()
        seen = {s for r in store["imports"] for s in r["source"]}
        new = [s for s in sources(EXPORT) if f"{s.name}:{s.stat().st_size}" not in seen]
        if new:
            try:
                files = (f for s in new for f in iter_source(s))
                merge.merge(store, read_raw(files), [f"{s.name}:{s.stat().st_size}" for s in new], time.time() * 1000)
                save_store(store)
            except Exception as e:  # shown to the user in the UI, never swallowed
                state["error"] = f"Non riesco a leggere l'export: {e}"
        if store["imports"]:
            state["data"], state["demo"] = compute(store), False
        else:
            state["data"], state["demo"] = parse(demo.files()), True


def labels():
    return json.loads(LABELS.read_text(encoding="utf-8")) if LABELS.exists() else {}


def counted(c, lab):
    """A chat counts if the user said so; otherwise if it looks like a woman."""
    return lab.get(c["id"], c["gender"]["guess"] == "f")


def manual_links():
    return json.loads(LINKS.read_text(encoding="utf-8")) if LINKS.exists() else {}


def all_links():
    """Automatic links (story replies, exact names) plus the ones chosen by hand, which win."""
    import links
    d = state["data"]
    snap = d["follow_snaps"][-1] if d.get("follow_snaps") else None
    auto = links.automatic(d["threads"], d["me"], d.get("folders", {}), snap, [c["id"] for c in d["contacts"]])
    return {k: u for k, u in {**auto, **manual_links()}.items() if u}


def contacts():
    lab = labels()
    ln = all_links()
    return [{**c, "counted": counted(c, lab), "manual": c["id"] in lab, "username": ln.get(c["id"])} for c in state["data"]["contacts"]]


def link_options(cid):
    """Likely accounts for a chat, and every account to search in, with who follows whom."""
    import links
    d = state["data"]
    snap = d["follow_snaps"][-1] if d.get("follow_snaps") else None
    t = d["threads"].get(cid)
    cands = links.candidates(t, d["me"], d.get("folders", {}).get(cid, ""), snap) if t and snap else []
    accts = sorted(links.accounts(snap))
    return {"candidates": cands, "accounts": accts,
            "followers": sorted(set(snap["followers"])) if snap else [], "following": sorted(set(snap["following"])) if snap else [],
            "current": all_links().get(cid), "manual": cid in manual_links()}


def analytics(scope):
    d = state["data"]
    if scope != "marked":
        return d["analytics"]
    keep = {c["id"] for c in contacts() if c["counted"]}
    return chat_analytics({k: t for k, t in d["threads"].items() if k in keep}, d["me"], d["export_end"])


def verdicts():
    """Preciosa / misteriosa / malmostosa on the chats that count (labels.json first, then the gender guess)."""
    from verdicts import chat_verdicts
    d = state["data"]
    keep = {c["id"] for c in contacts() if c["counted"]}
    return chat_verdicts(d["threads"], d["me"], d["export_end"], keep)


def verdicts_and_chances():
    import links
    v = verdicts()
    ln = all_links()
    snaps = state["data"].get("follow_snaps") or []
    return {"verdicts": v, "chances": links.chances(v, ln, snaps), "has_follow": bool(snaps),
            "unlinked": sum(1 for x in v if x["label"] == "preciosa" and x["id"] not in ln)}


def status():
    d = state["data"]
    return {"demo": state["demo"], "error": state["error"], "me": d["me"], "counts": d["counts"],
            "imports": d["imports"], "follow_status": d["follow_status"], "follow_at": d["follow_at"]}


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **kw):
        super().__init__(*a, directory=str(WEB), **kw)

    def end_headers(self):
        self.send_header("Cache-Control", "no-cache")  # always serve the latest UI files
        super().end_headers()

    def _json(self, data, code=200):
        body = json.dumps(data, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        d = state["data"]
        routes = {
            "/api/status": lambda: status(),
            "/api/contacts": lambda: {**status(), "contacts": contacts()},
            "/api/malmostose": lambda: {**status(), "malmostose": d["malmostose"], "changes": d["follow_changes"]},
            "/api/analytics": lambda: {**status(), "analytics": analytics("all")},
            "/api/analytics?scope=marked": lambda: {**status(), "analytics": analytics("marked")},
            "/api/verdicts": lambda: {**status(), **verdicts_and_chances()},
        }
        if self.path in routes:
            return self._json(routes[self.path]())
        if self.path.startswith("/api/link-options?id="):
            from urllib.parse import unquote
            return self._json(link_options(unquote(self.path.split("=", 1)[1])))
        return super().do_GET()

    def do_POST(self):
        if self.path == "/api/reload":
            reload_export()
            return self._json(status(), 422 if state["error"] else 200)
        if self.path == "/api/label":
            req = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
            with lock:
                lab = labels()
                if req.get("counted") is None:
                    lab.pop(req.get("id"), None)   # back to the automatic guess
                else:
                    lab[req["id"]] = bool(req["counted"])
                LABELS.write_text(json.dumps(lab, ensure_ascii=False, indent=1), encoding="utf-8")
            return self._json({"ok": True})
        if self.path == "/api/link":
            req = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
            with lock:
                ln = manual_links()
                if req.get("username") is None:
                    ln.pop(req.get("id"), None)   # back to automatic
                else:
                    ln[req["id"]] = str(req["username"]).strip().lstrip("@")   # "" = none of these accounts
                LINKS.write_text(json.dumps(ln, ensure_ascii=False, indent=1), encoding="utf-8")
            return self._json({"ok": True})
        if self.path != "/api/suggest":
            return self._json({"error": "not found"}, 404)
        length = int(self.headers.get("Content-Length", 0))
        req = json.loads(self.rfile.read(length) or b"{}")
        if not req.get("message", "").strip():
            return self._json({"error": "Manca il messaggio a cui rispondere."}, 400)
        if not state["demo"]:
            return self._json({"error": "La generazione con il modello locale non è ancora collegata: è il prossimo passo."}, 501)
        sugg = DEMO_REPLIES.get(req.get("contact"), DEMO_REPLIES["default"])
        return self._json({"demo": True, "suggestions": sorted(sugg, key=lambda s: -s["p"])})

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    reload_export()
    print("Export:", state["error"] or ("vuoto, uso l'export di esempio" if state["demo"] else state["data"]["counts"]))
    print(f"Malmostosa su http://localhost:{PORT}")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
