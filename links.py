"""Which Instagram account a chat is, and the chances lost or dropped. Same rules as android/.../core/Links.kt.

The export does not link chats to accounts (folders are named after the display name). A link comes from:
  - the chat's story links: one in a message of mine is a story of hers I replied to, so it names her; one in a
    message of hers is a story of mine she replied to, so it names me. My usernames (seen that way in 3+ chats) are
    skipped, and so is any username of "hers" seen in 3+ chats. Shared posts are not used: she often sends other
    people's posts;
  - else the name, when it matches exactly one account and that account no other chat;
  - or a choice by hand (links.json on this PC), which always wins.
"""
import re
import unicodedata
from collections import Counter

STORY = re.compile(r"instagram\.com/stories/([A-Za-z0-9._]+)/")


def norm(s):
    s = unicodedata.normalize("NFKD", unicodedata.normalize("NFKC", s or ""))
    return re.sub(r"[^a-z0-9]", "", s.encode("ascii", "ignore").decode().lower())


def accounts(snap):
    return set(snap["followers"]) | set(snap["following"]) if snap else set()


def hints(thread, me):
    """Usernames in the chat's story links: hers as "user", mine as "~user", with counts."""
    c = Counter()
    for m in thread["messages"]:
        found = STORY.search(((m.get("share") or {}).get("link")) or "")
        if found:
            u = found.group(1).lower()
            c[u if m.get("sender_name") == me else "~" + u] += 1
    return c


def similarity(a, b):
    if not a and not b:
        return 1.0
    prev = list(range(len(b) + 1))
    for i in range(1, len(a) + 1):
        cur = [i] + [0] * len(b)
        for j in range(1, len(b) + 1):
            cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] != b[j - 1]))
        prev = cur
    return 1 - prev[-1] / max(len(a), len(b))


def automatic(threads, me, folders, snap, ids):
    """chat id -> username, from story links first, then from an exact and unique name match."""
    hs = {k: hints(threads[k], me) for k in threads}
    mine_seen = Counter(u[1:] for h in hs.values() for u in h if u.startswith("~"))
    mine = {u for u, n in mine_seen.items() if n >= 3}
    spread = Counter(u for h in hs.values() for u in h if not u.startswith("~"))
    from_shares = {}
    for k in ids:
        if k not in hs:
            continue
        cand = sorted(((u, n) for u, n in hs[k].items() if not u.startswith("~") and u not in mine and spread[u] < 3),
                      key=lambda x: (-x[1], x[0]))
        if cand:
            from_shares[k] = cand[0][0]
    by_norm = {}
    for u in accounts(snap):
        by_norm.setdefault(norm(u), []).append(u)
    hits = {}
    for k in ids:
        if k in from_shares or k not in threads:
            continue
        name = next(iter(threads[k]["participants"] - {me}), "")
        keys = {x for x in (norm(folders.get(k, "").rsplit("_", 1)[0]), norm(name)) if len(x) >= 3}
        found = sorted({u for x in keys for u in by_norm.get(x, [])})
        if len(found) == 1:
            hits[k] = found[0]
    taken = Counter(hits.values())
    by_name = {k: u for k, u in hits.items() if taken[u] == 1 and u not in from_shares.values()}
    return {**by_name, **from_shares}


def candidates(thread, me, folder, snap, limit=6):
    name = next(iter(thread["participants"] - {me}), "")
    keys = {x for x in (norm(folder.rsplit("_", 1)[0]), norm(name)) if len(x) >= 3}
    if not keys:
        return []
    scored = []
    for u in accounts(snap):
        nu = norm(u)
        s = max(2.0 if nu == k else 1.0 + similarity(k, nu) / 2 if len(k) >= 4 and k in nu else similarity(k, nu) for k in keys)
        if s >= 0.6:
            scored.append((u, s))
    return [u for u, _ in sorted(scored, key=lambda x: (-x[1], x[0]))[:limit]]


def chances(verdicts, links, snaps):
    """Preciose lost (they don't follow you) and dropped (they follow you, you don't follow them)."""
    if not snaps:
        return {"lost": [], "dropped": []}
    last = snaps[-1]

    def since(u, side):
        idx = [i for i, s in enumerate(snaps) if u in s[side]]
        return snaps[idx[-1] + 1]["at"] if idx and idx[-1] + 1 < len(snaps) else None

    lost, dropped = [], []
    for v in verdicts:
        u = links.get(v["id"])
        if v["label"] != "preciosa" or not u:
            continue
        if u not in last["followers"]:
            lost.append({**v, "username": u, "since": since(u, "followers")})
        elif u not in last["following"]:
            dropped.append({**v, "username": u, "since": since(u, "following")})
    return {"lost": lost, "dropped": dropped}
