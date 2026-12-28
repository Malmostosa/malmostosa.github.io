"""Reads the official Instagram export ("Download your information", JSON format).

Accepts any mix of .zip files and extracted folders inside export/.
Large exports arrive split into several zips, so every source is merged.
"""
import calendar
import json
import re
import statistics
import time
import zipfile
from pathlib import Path

from analytics import LIKE_NOTICE

FOLLOWERS = re.compile(r"followers_and_following/followers(_\d+)?\.json$")
FOLLOWING = re.compile(r"followers_and_following/following\.json$")
INBOX = re.compile(r"messages/inbox/([^/]+)/message_\d+\.json$")
# the same two lists when the export was downloaded in HTML format
FOLLOWERS_HTML = re.compile(r"followers_and_following/followers(_\d+)?\.html$")
FOLLOWING_HTML = re.compile(r"followers_and_following/following\.html$")
_HTML_ENTRY = re.compile(r'href="https://www\.instagram\.com/(?:_u/)?([^"/?#]+)[^"]*".*?<div>([A-Za-zà]{3}) (\d{1,2}), (\d{4}) (\d{1,2}):(\d{2}) ([ap]m)</div>', re.S)
_MONTHS = {m: i + 1 for i, m in enumerate("gen feb mar apr mag giu lug ago set ott nov dic".split())} | \
          {m: i + 1 for i, m in enumerate("jan feb mar apr may jun jul aug sep oct nov dec".split())}

REPLY_WINDOW_MS = 24 * 3600 * 1000   # a reply must arrive within 24 h
RECENT_CUTOFF_MS = 14 * 24 * 3600 * 1000  # the export ends here: the last 2 weeks of "no reply" are unknown, not real


def fix_text(s):
    """Instagram writes UTF-8 bytes as \\u00xx escapes ("Ã¨" instead of "è")."""
    try:
        return s.encode("latin-1").decode("utf-8")
    except (UnicodeEncodeError, UnicodeDecodeError):
        return s


def fix(obj):
    if isinstance(obj, str):
        return fix_text(obj)
    if isinstance(obj, list):
        return [fix(x) for x in obj]
    if isinstance(obj, dict):
        return {k: fix(v) for k, v in obj.items()}
    return obj


def sources(export_dir):
    """The zips and extracted folders in export_dir, in name order."""
    return [s for s in sorted(Path(export_dir).iterdir()) if s.suffix == ".zip" or s.is_dir()]


def iter_source(src):
    """Yield (path inside export, parsed json) for every .json we use in one zip or folder."""
    def wanted(n):
        return any(r.search(n) for r in (FOLLOWERS, FOLLOWING, INBOX, FOLLOWERS_HTML, FOLLOWING_HTML))

    def load(name, data):   # HTML stays text; JSON is parsed and its encoding fixed
        return data.decode("utf-8") if name.endswith(".html") else fix(json.loads(data))
    if src.suffix == ".zip":
        with zipfile.ZipFile(src) as z:
            for name in z.namelist():
                if wanted(name):
                    yield name, load(name, z.read(name))
    elif src.is_dir():
        for p in src.rglob("*"):
            rel = p.relative_to(src).as_posix()
            if p.is_file() and wanted(rel):
                yield rel, load(rel, p.read_bytes())


def iter_json(export_dir):
    """Every source in export_dir, as one stream."""
    for src in sources(export_dir):
        yield from iter_source(src)


def _username(entry):
    """Older exports put the username in string_list_data[0].value; newer ones in title."""
    sld = (entry.get("string_list_data") or [{}])[0]
    name = entry.get("title") or sld.get("value")
    if not name:
        m = re.search(r"instagram\.com/(?:_u/)?([^/?#]+)", sld.get("href", ""))
        name = m and m.group(1)
    return (name or "").lower(), sld.get("timestamp")


def people_from_html(html):
    """{username: follow date in seconds} from followers_N.html / following.html. The HTML shows the date
    to the minute ("dic 24, 2026 4:19 am"), read as UTC; JSON has it to the second."""
    out = {}
    for block in html.split("uiBoxWhite noborder")[1:]:
        m = _HTML_ENTRY.search(block)
        if not m:
            continue
        user, mon, day, year, hh, mm, ap = m.groups()
        month = _MONTHS.get(mon.lower())
        ts = None
        if month:
            h = int(hh) % 12 + (12 if ap == "pm" else 0)
            ts = int(calendar.timegm((int(year), month, int(day), h, int(mm), 0)))
        out[user.lower()] = ts
    return out


def _relative(ts_ms, now_ms):
    days = int((now_ms - ts_ms) // 86_400_000)
    if days <= 0:
        return "oggi"
    if days == 1:
        return "ieri"
    if days < 14:
        return f"{days} giorni fa"
    if days < 60:
        return f"{days // 7} settimane fa"
    if days < 730:
        return f"{days // 30} mesi fa"
    return f"{days // 365} anni fa"


def _thread_stats(msgs, me, export_end):
    """Collapse messages into turns, then measure how often my turns get an answer."""
    turns = []
    for m in sorted(msgs, key=lambda m: m["timestamp_ms"]):
        if turns and turns[-1]["sender"] == m.get("sender_name"):
            turns[-1]["end"] = m["timestamp_ms"]
        else:
            turns.append({"sender": m.get("sender_name"), "start": m["timestamp_ms"], "end": m["timestamp_ms"]})
    asked = answered = 0
    gaps = []
    for i, t in enumerate(turns):
        if t["sender"] != me or t["end"] > export_end - RECENT_CUTOFF_MS:
            continue
        asked += 1
        nxt = turns[i + 1] if i + 1 < len(turns) else None
        if nxt and nxt["start"] - t["end"] <= REPLY_WINDOW_MS:
            answered += 1
            gaps.append((nxt["start"] - t["end"]) / 60000)
    return {
        "reply_rate": round(answered / asked, 2) if asked else None,
        "median_reply_min": round(statistics.median(gaps)) if gaps else None,
        "my_turns": asked,
    }


def load_export(export_dir, now_ms=None):
    """One-shot: every source in export_dir read as a single export (used by tests and tools)."""
    return parse(iter_json(export_dir), now_ms)


def parse(files, now_ms=None):
    """files: iterable of (path inside the export, parsed and encoding-fixed json)."""
    import merge
    now_ms = now_ms or time.time() * 1000
    store = merge.empty()
    merge.merge(store, read_raw(files), "export", now_ms)
    return compute(store, now_ms)


def read_raw(files):
    """Collects what we use from one export (all its zips), without deciding anything yet."""
    followers = following = None
    follow_format = "json"
    threads = {}
    found = False
    for path, data in files:
        if FOLLOWERS_HTML.search(path) or FOLLOWING_HTML.search(path):
            found, follow_format = True, "html"
            people = people_from_html(data)
            if FOLLOWERS_HTML.search(path):
                followers = {**(followers or {}), **people}
            else:
                following = {**(following or {}), **people}
        elif FOLLOWERS.search(path):
            found = True
            followers = followers if followers is not None else {}
            items = data if isinstance(data, list) else data.get("relationships_followers", [])
            for e in items:
                u, ts = _username(e)
                if u:
                    followers[u] = ts
        elif FOLLOWING.search(path):
            found = True
            following = following if following is not None else {}
            for e in data.get("relationships_following", []):
                u, ts = _username(e)
                if u:
                    following[u] = ts
        elif m := INBOX.search(path):
            found = True
            t = threads.setdefault(m.group(1), {"participants": set(), "messages": [], "title": None})
            t["participants"].update(p["name"] for p in data.get("participants", []))
            t["messages"].extend(x for x in data.get("messages", []) if "timestamp_ms" in x)
            t["title"] = t["title"] or data.get("title")
    if not found:
        raise ValueError("Nell'export non ho trovato né follower né messaggi. È in formato JSON?")
    return {"threads": threads, "followers": followers, "following": following, "follow_format": follow_format}


def _threads_for_analysis(store):
    """The store's chats in the shape the statistics expect: today's names, the owner's current name
    on every message of theirs (decided at import time), reactions attributed the same way."""
    me = store["me"]
    out = {}
    for key, st in store["threads"].items():
        others = st["others"]
        one_to_one = len(others) == 1
        other = others[0] if one_to_one else None
        msgs, likes = [], []
        for m in st["messages"]:
            if LIKE_NOTICE.match(m.get("content") or ""):
                if not m["mine"]:
                    likes.append(m["timestamp_ms"])   # when they liked something of mine; not a message
                continue
            x = {k: v for k, v in m.items() if k != "mine"}
            if one_to_one:
                x["sender_name"] = me if m["mine"] else other
            if m.get("reactions"):
                x["reactions"] = [{**{k: v for k, v in r.items() if k != "mine"},
                                   "actor": me if r["mine"] else (other or r.get("actor"))} for r in m["reactions"]]
            msgs.append(x)
        out[key] = {"participants": set(others) | {me}, "messages": msgs, "likes": sorted(set(likes)), "title": None}
    return out


def compute(store, now_ms=None):
    """Everything the screens show, from the merged history."""
    from analytics import chat_analytics
    from verdicts import chat_verdicts
    import gender
    import merge

    now_ms = now_ms or time.time() * 1000
    me = store["me"]
    threads = _threads_for_analysis(store)
    snaps = store["follow"]
    followers = snaps[-1]["followers"] if snaps else {}
    following = snaps[-1]["following"] if snaps else {}
    malmostose = sorted(
        ({"username": u, "followed_at": ts} for u, ts in following.items() if u not in followers),
        key=lambda x: -(x["followed_at"] or 0),
    )
    for x in malmostose:
        x["followed_label"] = _relative(x["followed_at"] * 1000, now_ms) if x["followed_at"] else None
    export_end = max((m["timestamp_ms"] for t in threads.values() for m in t["messages"]), default=now_ms)

    contacts = []
    for key, t in threads.items():
        st = store["threads"][key]
        if len(st["others"]) != 1 or not t["messages"]:
            continue  # only 1:1 chats; groups behave differently
        last = max(m["timestamp_ms"] for m in t["messages"])
        name, handle = st["names"][-1]["name"], st["names"][-1]["handle"]
        contacts.append({
            "id": key,
            "name": name,
            "handle": handle,
            "aliases": [n for n in st["names"][:-1]],   # earlier names/usernames, oldest first
            "messages": len(t["messages"]),
            "last": _relative(last, now_ms),
            **_thread_stats(t["messages"], me, export_end),
            "gender": gender.guess(t["messages"], me, name, handle),
        })
    contacts.sort(key=lambda c: (-c["messages"], c["id"]))

    last_import = store["imports"][-1] if store["imports"] else None
    return {
        "me": me,
        "contacts": contacts,
        "malmostose": malmostose,
        "counts": {"followers": len(followers), "following": len(following), "threads": len(threads)},
        "analytics": chat_analytics(threads, me, export_end),
        # preciosa / misteriosa / malmostosa for the chats that count by default (the server redoes it with labels.json)
        "verdicts": chat_verdicts(threads, me, export_end, {c["id"] for c in contacts if c["gender"]["guess"] == "f"}),
        "follow_changes": merge.follow_changes(snaps[-2], snaps[-1]) if len(snaps) >= 2 else None,
        "follow_status": last_import["follow"] if last_import else None,
        "follow_at": snaps[-1]["at"] if snaps else None,
        "imports": [{k: v for k, v in r.items() if k != "renamed_chats"} | {"renamed_chats": len(r["renamed_chats"])}
                    for r in store["imports"]],
        "threads": threads,  # kept in memory for the reply generator and the filtered analytics
        "folders": {k: st["folder"] for k, st in store["threads"].items()},   # for linking chats to accounts
        "follow_snaps": snaps,
        "export_end": export_end,
    }
