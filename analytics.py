"""Statistics on 1:1 chats, computed locally. No model involved: just counting."""
import re
import statistics
from collections import Counter
from datetime import datetime

H = 3600 * 1000
NEW_CONVERSATION_MS = 6 * H   # silence after which the next message "starts" a conversation
REPLY_WINDOW_MS = 24 * H
STALE_MS = 14 * 24 * H

WORD = re.compile(r"[a-zàèéìòóù']{3,}")
EMOJI = re.compile("[\U0001F300-\U0001FAFF☀-➿❤]")
STOP = set("""
che non per una con del della dei delle nel nella sono sei hai ho abbiamo come anche
più piu cosa questo questa quello quella però pero poi già gia mai solo tutto tutti
ma se mi ti ci si lo la le li gli il un uno ed ad al alla allo agli alle dal dalla da
di da in su tra fra io tu lui lei noi voi loro mio mia tuo tua suo sua era ero fare fatto
dove quando perché perche chi cui qui qua ora adesso molto tanto poco bene ancora sempre
essere stato stata hanno avere sia comunque allora quindi dopo prima oggi domani ieri
the and you that this have una' c'è c'e l'ho
""".split())
# Lines Instagram writes in place of a real message (reactions, deleted messages, ...).
SYSTEM = re.compile(r"(mi piace|liked a message|reacted|ha reagito|unsent a message|ha annullato l'invio)", re.I)
# The notice Instagram adds as a message from them when they like / react to one of mine. It is not a message:
# the reaction is already on the liked message. Its time is the only record of WHEN they liked it.
# Seen: "Liked a message", "giulia.rx liked a message", "Reacted ❤️ to your message " (trailing space).
LIKE_NOTICE = re.compile(r"^\s*(?:[\w.]+ )?(liked a message|reacted .{1,12} to your message|"
                         r"ha messo \"?mi piace\"? a un messaggio|ha reagito con .{1,12} al tuo messaggio)\s*$", re.I)
# A like nobody follows up within this time closes the exchange: measured on the owner's chats, it is followed by
# as much silence as no answer at all, so it counts as a closing, not as interest.
LIKE_CLOSES_MS = 6 * 3600 * 1000
# Words that usually mean "let's meet" or "give me your number". Approximate on purpose.
DATE = re.compile(r"\b(usciamo|uscire insieme|ci vediamo|vediamoci|caff[eè]|aperitiv|cena insieme|il tuo numero|mio numero|whatsapp)", re.I)
LONG_CHAT = 20          # messages for a chat to count as a real conversation
DATE_WITHIN = 150       # look for DATE only in a chat's first messages: later, friends say "ci vediamo" all the time
SLOT_H = 4              # reply-speed grid: 6 slots of 4 hours per weekday
INTEREST_MONTHS = 12     # "chi ti cerca": signals over the export's last 12 months
MIN_REPLIES = 15         # fewer replies than this in a slot: not shown


def _median(xs):
    return round(statistics.median(xs)) if xs else None


MESI = "gen feb mar apr mag giu lug ago set ott nov dic".split()


def _label(ts_ms):
    d = datetime.fromtimestamp(ts_ms / 1000)
    return f"{MESI[d.month - 1]} {d.year}"


def _top(counter, k):
    """Most common first; ties alphabetical, so the order doesn't depend on which chat was read first."""
    return sorted(counter.items(), key=lambda kv: (-kv[1], kv[0]))[:k]


def _month_index(ts_ms, end):
    """0 = the export's last month, 1 = the one before, ..."""
    d = datetime.fromtimestamp(ts_ms / 1000)
    return (end.year * 12 + end.month) - (d.year * 12 + d.month)


def _trend(recent, before):
    if recent >= 3 and recent > before and 2 * recent >= 3 * before:
        return "up"
    if before >= 3 and before > recent and 2 * before >= 3 * recent:
        return "down"
    return "flat"


def chat_analytics(threads, me, export_end):
    sent = received = shares_sent = shares_received = 0
    starts = starts_me = 0
    heat = [[0] * 24 for _ in range(7)]   # [weekday][hour] of my messages
    months = {}
    my_gaps, their_gaps = [], []
    words, emojis = Counter(), Counter()
    contacts, pending = [], []
    first = last_ts = None
    end_dt = datetime.fromtimestamp(export_end / 1000)
    interest = []
    funnel = {"opened": 0, "replied": 0, "talked": 0, "date": 0, "they_opened": 0}
    # minutes until they answer a message of mine that reopens the chat (after NEW_CONVERSATION_MS of silence),
    # by when I wrote it. Replies inside a running conversation take seconds everywhere and say nothing about timing.
    speed = [[[] for _ in range(24 // SLOT_H)] for _ in range(7)]

    for folder, t in threads.items():
        others = t["participants"] - {me}
        if len(others) != 1 or not t["messages"]:
            continue
        name = next(iter(others))
        msgs = sorted(t["messages"], key=lambda m: m["timestamp_ms"])
        c_mine = c_starts = c_starts_me = 0
        prev = None
        got_reply = date_talk = False
        opened_at = None   # my message that reopened the chat, still waiting for their answer
        # signals that come from them unprompted: replies to my stories, reactions to my messages (last 12 months)
        sig = {"story_replies": 0, "reactions": 0, "my_story_replies": 0, "my_reactions": 0}
        sig_months = [0] * INTEREST_MONTHS
        for i, m in enumerate(msgs):
            ts = m["timestamp_ms"]
            mine = m.get("sender_name") == me
            dt = datetime.fromtimestamp(ts / 1000)
            first = ts if first is None else min(first, ts)
            last_ts = ts if last_ts is None else max(last_ts, ts)
            row = months.setdefault(dt.strftime("%Y-%m"), [0, 0])
            row[0 if mine else 1] += 1
            text = m.get("content") or ""
            if mine:
                sent += 1
                c_mine += 1
                heat[dt.weekday()][dt.hour] += 1
                shares_sent += "share" in m
                if text and not SYSTEM.search(text):
                    words.update(w for w in WORD.findall(text.lower()) if w not in STOP)
                    emojis.update(EMOJI.findall(text))
            else:
                received += 1
                got_reply = True
                shares_received += "share" in m
                if opened_at is not None and ts - opened_at <= REPLY_WINDOW_MS:
                    p = datetime.fromtimestamp(opened_at / 1000)
                    speed[p.weekday()][p.hour // SLOT_H].append((ts - opened_at) / 60000)
                opened_at = None
            k = _month_index(ts, end_dt)
            if 0 <= k < INTEREST_MONTHS:
                story = "/stories/" in ((m.get("share") or {}).get("link") or "")
                rx_me = sum(r.get("actor") == me for r in m.get("reactions") or [])
                rx_them = len(m.get("reactions") or []) - rx_me
                if mine:
                    sig["my_story_replies"] += story
                else:
                    sig["story_replies"] += story
                sig["reactions"] += rx_them
                sig["my_reactions"] += rx_me
                sig_months[INTEREST_MONTHS - 1 - k] += (story and not mine) + rx_them
            if not date_talk and i < DATE_WITHIN and DATE.search(text) and not SYSTEM.search(text):
                date_talk = True

            if prev is None or ts - prev["timestamp_ms"] >= NEW_CONVERSATION_MS:
                opened_at = ts if mine else None
                starts += 1
                c_starts += 1
                starts_me += mine
                c_starts_me += mine
            elif prev.get("sender_name") != m.get("sender_name") and ts - prev["timestamp_ms"] <= REPLY_WINDOW_MS:
                (my_gaps if mine else their_gaps).append((ts - prev["timestamp_ms"]) / 60000)
            prev = m

        contacts.append({
            "id": folder, "name": name, "messages": len(msgs),
            "mine_share": round(c_mine / len(msgs), 2),
            "started_by_me": round(c_starts_me / c_starts, 2) if c_starts else None,
        })
        # their likes: a like nobody follows up (LIKE_CLOSES_MS) closes the exchange; it is taken out of the interest
        # signals (the reaction is counted on the liked message) and shown on its own
        times = [m["timestamp_ms"] for m in msgs]
        sig["closing_likes"] = 0
        j = 0
        for like in sorted(t.get("likes", [])):
            while j < len(times) and times[j] <= like:
                j += 1
            if j < len(times) and times[j] - like <= LIKE_CLOSES_MS:
                continue
            k = _month_index(like, end_dt)
            if 0 <= k < INTEREST_MONTHS:
                sig["closing_likes"] += 1
                idx = INTEREST_MONTHS - 1 - k
                if sig_months[idx] > 0:
                    sig_months[idx] -= 1
                    sig["reactions"] = max(0, sig["reactions"] - 1)
        if sum(sig_months):
            recent, before = sum(sig_months[-3:]), sum(sig_months[-6:-3])
            interest.append({"id": folder, "name": name, **sig, "monthly": sig_months,
                             "recent": recent, "before": before, "trend": _trend(recent, before)})
        if msgs[0]["timestamp_ms"] < export_end - STALE_MS:  # too recent: the answer may still come
            if msgs[0].get("sender_name") == me:
                funnel["opened"] += 1
                funnel["replied"] += got_reply
                funnel["talked"] += got_reply and len(msgs) >= LONG_CHAT
                funnel["date"] += got_reply and len(msgs) >= LONG_CHAT and date_talk
            else:
                funnel["they_opened"] += 1
        tail = msgs[-1]
        if tail.get("sender_name") == me and tail["timestamp_ms"] < export_end - STALE_MS:
            pending.append({"id": folder, "name": name, "ts": tail["timestamp_ms"], "since": _label(tail["timestamp_ms"])})

    contacts.sort(key=lambda c: (-c["messages"], c["id"]))
    pending.sort(key=lambda p: (-p["ts"], p["id"]))
    interest.sort(key=lambda x: (-x["recent"], -sum(x["monthly"]), x["id"]))
    month_keys = sorted(months)[-24:]
    speed_n = [[len(c) for c in row] for row in speed]
    speed_med = [[_median(c) if len(c) >= MIN_REPLIES else None for c in row] for row in speed]
    best = sorted(((speed_med[d][k], -speed_n[d][k], d, k) for d in range(7) for k in range(len(speed[d]))
                   if speed_med[d][k] is not None))[:3]
    return {
        "range": {"from": _label(first), "to": _label(last_ts)} if first else None,
        "totals": {
            "contacts": len(contacts), "messages": sent + received, "sent": sent, "received": received,
            "shares_sent": shares_sent, "shares_received": shares_received,
        },
        "started_by_me": round(starts_me / starts, 2) if starts else None,
        "reply_minutes": {"me": _median(my_gaps), "them": _median(their_gaps)},
        "heatmap": heat,
        "monthly": [{"month": k, "sent": months[k][0], "received": months[k][1]} for k in month_keys],
        "top_contacts": contacts[:8],
        "pending": pending[:6],
        "pending_count": len(pending),
        "words": _top(words, 18),
        "emojis": _top(emojis, 8),
        "funnel": funnel,
        "interest": interest[:10],
        "interest_count": len(interest),
        "reply_speed": {
            "slot_hours": SLOT_H, "min_replies": MIN_REPLIES, "median": speed_med, "n": speed_n,
            "best": [{"day": d, "slot": k, "median": m, "n": -nn} for m, nn, d, k in best],
        },
    }
