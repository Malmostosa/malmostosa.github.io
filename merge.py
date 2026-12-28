"""Merges Instagram exports into one history, so a later export can cover just the last month.

What is kept (the "store", a plain dict saved as gzipped JSON by the server):
  - every 1:1 and group chat, keyed by the number at the end of its export folder ("giulia.rx_123" -> "123").
    The username in front can change; the number is the conversation and stays.
  - each chat's messages, de-duplicated across exports. Within one export nothing is collapsed (two photos
    sent in the same millisecond are two messages); across exports a message counts once.
  - each message's "mine" flag, decided when it was imported, so a later change of my display name
    doesn't turn my old messages into someone else's.
  - the names and usernames a chat had over time.
  - follower/following snapshots, only from exports that look complete.
"""
import re
from analytics import LIKE_NOTICE
from collections import Counter, defaultdict

STORE_VERSION = 1
PARTIAL_RATIO = 0.7   # a follower list shorter than 70% of the previous one: probably a date-limited export
_KEY = re.compile(r"_(\d+)$")


def empty():
    return {"version": STORE_VERSION, "me": None, "me_names": [], "threads": {}, "follow": [], "imports": []}


def thread_key(folder):
    m = _KEY.search(folder)
    return m.group(1) if m else folder


def msg_key(m):
    """Same message in two exports: same instant, same text, same kind. The sender is left out on purpose:
    display names change between exports."""
    share = m.get("share") or {}
    return (m["timestamp_ms"], m.get("content"), bool(m.get("share")), "/stories/" in (share.get("link") or ""))


def detect_me(raw, known):
    """The owner is in every thread. With few threads (a one-month export) counts tie, so a name
    already known from earlier imports wins."""
    counts = Counter(n for t in raw["threads"].values() for n in t["participants"])
    if not counts:
        return None
    for name in reversed(known):
        if name in counts and counts[name] == max(counts.values()):
            return name
    return counts.most_common(1)[0][0]


def _normalise(m, me):
    out = dict(m)
    out["mine"] = m.get("sender_name") == me
    if m.get("reactions"):
        out["reactions"] = [{**r, "mine": r.get("actor") == me} for r in m["reactions"]]
    return out


def _merge_messages(old, new):
    """Per message key keep max(copies in old, copies in new), preferring the newer copies (they carry
    reactions added since). New ones first in file order, then the old ones not covered, then a stable
    sort by time: the result doesn't depend on hash order (Kotlin does exactly the same)."""
    new_count, old_count, seen = Counter(map(msg_key, new)), Counter(map(msg_key, old)), Counter()
    out = list(new)
    for m in old:
        k = msg_key(m)
        seen[k] += 1
        if seen[k] > new_count[k]:
            out.append(m)
    out.sort(key=lambda m: m["timestamp_ms"])
    return out, sum(max(0, c - old_count[k]) for k, c in new_count.items())


def follow_changes(prev, new):
    """Who left, who arrived, and who just changed username, between two snapshots.
    A rename looks like one account gone and one new; the follow date (to the second) stays the same,
    so a gone/new pair with the same, unique date is taken as a rename."""
    def diff(a, b):
        gone, added = set(a) - set(b), set(b) - set(a)
        gone_ts = Counter(a[u] for u in gone if a[u] is not None)
        added_by_ts = defaultdict(list)
        for u in added:
            if b[u] is not None:
                added_by_ts[b[u]].append(u)
        renames = []
        for u in sorted(gone):
            t = a[u]
            if t is not None and gone_ts[t] == 1 and len(added_by_ts.get(t, [])) == 1:
                renames.append({"from": u, "to": added_by_ts[t][0]})
        froms, tos = {r["from"] for r in renames}, {r["to"] for r in renames}
        return sorted(gone - froms), sorted(added - tos), renames

    # dates are to the second in JSON, to the minute in HTML: only same-format snapshots can be matched on them
    comparable = prev.get("format", "json") == new.get("format", "json")
    if comparable:
        lost, gained, r1 = diff(prev["followers"], new["followers"])
        dropped, followed, r2 = diff(prev["following"], new["following"])
    else:
        nodates = lambda d: dict.fromkeys(d)
        lost, gained, r1 = diff(nodates(prev["followers"]), nodates(new["followers"]))
        dropped, followed, r2 = diff(nodates(prev["following"]), nodates(new["following"]))
    renamed = {(r["from"], r["to"]): r for r in r1 + r2}
    return {
        "since": prev["at"], "at": new["at"],
        "unfollowed_you": lost, "new_followers": gained,
        "you_unfollowed": dropped, "you_followed": followed,
        "renamed": sorted(renamed.values(), key=lambda r: r["from"]),
        "renames_checked": comparable,
    }


def merge(store, raw, source, now_ms):
    """Adds one export (all its zips, already read by importer.read_raw) to the store. Returns a report."""
    me = detect_me(raw, store["me_names"])
    if me:
        store["me"] = me
        if me not in store["me_names"]:
            store["me_names"].append(me)
    report = {"source": source, "at": now_ms, "new_messages": 0, "new_chats": 0, "chats": len(raw["threads"]),
              "renamed_chats": [], "follow": "missing"}

    for folder, t in raw["threads"].items():
        key = thread_key(folder)
        st = store["threads"].get(key)
        if st is None:
            st = store["threads"][key] = {"folder": folder, "others": [], "names": [], "messages": []}
            report["new_chats"] += 1
        others = sorted(t["participants"] - {me})
        if len(others) == 1:   # names are tracked for 1:1 chats only; a group's "name" is just its members
            name, handle = others[0], folder.rsplit("_", 1)[0]
            last = st["names"][-1] if st["names"] else None
            if last is None or last["name"] != name or last["handle"] != handle:
                if last is not None:
                    report["renamed_chats"].append({"id": key, "from": last, "to": {"name": name, "handle": handle}})
                st["names"].append({"name": name, "handle": handle, "seen": now_ms})
        st["folder"], st["others"] = folder, others
        new_msgs = [_normalise(m, me) for m in t["messages"]]
        merged, _ = _merge_messages(st["messages"], new_msgs)
        # like notices stay in the store (their time is when they liked) but are not news
        real = lambda ms: [m for m in ms if not LIKE_NOTICE.match(m.get("content") or "")]
        _, added = _merge_messages(real(st["messages"]), real(new_msgs))
        st["messages"] = merged
        if len(others) == 1:   # groups are kept but not used: their messages aren't counted as news
            report["new_messages"] += added

    if raw["followers"] is not None and raw["following"] is not None:
        snap = {"at": now_ms, "followers": raw["followers"], "following": raw["following"],
                "format": raw.get("follow_format", "json")}
        prev = store["follow"][-1] if store["follow"] else None
        if prev and (len(snap["followers"]) < PARTIAL_RATIO * len(prev["followers"])
                     or len(snap["following"]) < PARTIAL_RATIO * len(prev["following"])):
            report["follow"] = "partial"   # kept out: it would show half your followers as gone
        else:
            store["follow"].append(snap)
            report["follow"] = "used"
    elif raw["followers"] is not None or raw["following"] is not None:
        report["follow"] = "incomplete"
    store["imports"].append(report)
    return report
