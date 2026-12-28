"""Preciosa / Misteriosa / Malmostosa: how much she invests in a chat, from what she does in it.

Weights come from tools/investment.py on the owner's chats (2-week windows, last 4 years; outcome "she writes again
in the next 30 days"): only the descriptors with a stable, sensible sign are kept, rounded. The index compares chats
with each other, so the labels are thirds: the top third of the scored chats is preciosa, the bottom third malmostosa.

  - recent: her last 30 days before the export's end; with fewer than MIN_MSGS messages there, the last 4 years
    ("dallo storico"); with fewer than that in total, misteriosa without a score (too few to judge);
  - "tu": the same weights applied to what I do, placed among her scores (0-100);
  - before: the label the 30 days before would have had, when it was different.
Kept identical to android/.../core/Verdicts.kt (checked by GoldenTest).
"""
import math

from analytics import LIKE_CLOSES_MS, SYSTEM

H = 3_600_000
DAY = 24 * H
RECENT = 30 * DAY
HISTORY = 4 * 365 * DAY
MIN_MSGS = 8
NEW_CONV = 6 * H
# + helps, - hurts; on standardised descriptors (z-scores across the scored chats)
WEIGHTS = {
    "messaggi": 0.50, "quota": 0.25, "condivisioni": 0.25, "chiude": -0.25,
    "corte": -0.15, "storie": 0.15, "like_in_chat": 0.15, "like_che_chiudono": -0.10,
}
FEATURES = list(WEIGHTS)
# how each descriptor reads in a sentence, when it pushes the label
REASONS = {
    "messaggi": ("scrive tanto", "scrive poco"),
    "quota": ("la conversazione la porta avanti lei", "la conversazione la porti avanti tu"),
    "condivisioni": ("ti manda post e reel", None),
    "chiude": ("lascia a te l'ultima parola", "chiude lei le conversazioni"),
    "corte": ("risponde con frasi vere", "risponde a monosillabi"),
    "storie": ("risponde alle tue storie", None),
    "like_in_chat": ("mette like e continua a scrivere", None),
    "like_che_chiudono": (None, "chiude con un like"),
}


def features(msgs, likes, mine):
    """Descriptors of one side over a list of messages {ts, mine, text, share, story} (sorted) and like times."""
    own = [m for m in msgs if m["mine"] == mine]
    texts = [m["text"] for m in own if m["text"]]
    convs, cur = [], []
    for m in msgs:
        if cur and m["ts"] - cur[-1]["ts"] >= NEW_CONV:
            convs.append(cur)
            cur = []
        cur.append(m)
    if cur:
        convs.append(cur)
    times = [m["ts"] for m in msgs]
    closing = 0
    j = 0
    for x in sorted(likes):
        while j < len(times) and times[j] <= x:
            j += 1
        if not (j < len(times) and times[j] - x <= LIKE_CLOSES_MS):
            closing += 1
    return {
        "messaggi": math.log1p(len(own)),
        "quota": len(own) / len(msgs) if msgs else 0.0,
        "condivisioni": math.log1p(sum(m["share"] for m in own)),
        "chiude": sum(c[-1]["mine"] == mine for c in convs) / len(convs) if convs else 0.0,
        "corte": sum(len(t.split()) <= 3 for t in texts) / len(texts) if texts else 0.0,
        "storie": math.log1p(sum(m["story"] for m in own)),
        "like_in_chat": math.log1p(len(likes) - closing),
        "like_che_chiudono": math.log1p(closing),
    }


def _msgs(t, me):
    out = []
    for m in sorted(t["messages"], key=lambda m: m["timestamp_ms"]):
        text = m.get("content") or ""
        out.append({"ts": m["timestamp_ms"], "mine": m.get("sender_name") == me,
                    "text": "" if SYSTEM.search(text) else text, "share": "share" in m,
                    "story": "/stories/" in ((m.get("share") or {}).get("link") or "")})
    return out


def chat_verdicts(threads, me, export_end, ids):
    """One entry per chat in ids: label, scores and reasons."""
    rows = []
    for cid in sorted(ids):
        t = threads.get(cid)
        if not t or len(t["participants"] - {me}) != 1 or not t["messages"]:
            continue
        name = next(iter(t["participants"] - {me}))
        msgs = _msgs(t, me)
        likes = t.get("likes", [])

        def span(a, b):
            return [m for m in msgs if a <= m["ts"] < b], [x for x in likes if a <= x < b]

        rec, rec_l = span(export_end - RECENT, export_end + 1)
        source = "recenti"
        if len(rec) < MIN_MSGS:
            rec, rec_l = span(export_end - HISTORY, export_end + 1)
            source = "storico"
        prev, prev_l = span(export_end - 2 * RECENT, export_end - RECENT)
        row = {"id": cid, "name": name, "source": source, "messages": len(rec), "last": msgs[-1]["ts"]}
        if len(rec) >= MIN_MSGS:
            row["her"] = features(rec, rec_l, False)
            row["me"] = features(rec, [], True)
            if len(prev) >= MIN_MSGS and source == "recenti":
                row["prev"] = features(prev, prev_l, False)
        rows.append(row)

    scored = [r for r in rows if "her" in r]
    mean, std = {}, {}
    for f in FEATURES:
        vals = [r["her"][f] for r in scored]
        mean[f] = sum(vals) / len(vals) if vals else 0.0
        var = sum((v - mean[f]) ** 2 for v in vals) / len(vals) if vals else 0.0
        std[f] = math.sqrt(var) if var > 1e-12 else 1.0

    def parts(x):
        return {f: WEIGHTS[f] * (x[f] - mean[f]) / std[f] for f in FEATURES}

    def score(x):
        return round(sum(parts(x).values()), 6)

    ordered = sorted(scored, key=lambda r: (score(r["her"]), r["id"]))
    n = len(ordered)
    her_scores = [score(r["her"]) for r in ordered]
    lo_cut = her_scores[n // 3] if n >= 3 else None          # first score of the middle third
    hi_cut = her_scores[n - n // 3] if n >= 3 and n // 3 > 0 else None   # first score of the top third

    def label(s):
        if lo_cut is None:
            return "misteriosa"
        return "malmostosa" if s < lo_cut else "preciosa" if s >= hi_cut else "misteriosa"

    def pct(s):
        return round(100 * sum(1 for v in her_scores if v < s) / max(1, n - 1)) if n > 1 else 50

    out = []
    for r in rows:
        v = {"id": r["id"], "name": r["name"], "source": r["source"], "messages": r["messages"], "last": r["last"]}
        if "her" not in r:
            v.update(label="misteriosa", her=None, me=None, reasons=["troppo pochi messaggi per giudicare"], before=None)
        else:
            s = score(r["her"])
            v["label"] = label(s)
            v["her"] = min(100, pct(s))
            v["me"] = min(100, pct(score(r["me"])))
            p = parts(r["her"])
            ups = [REASONS[f][0] for f in sorted(FEATURES, key=lambda f: (-p[f], f)) if p[f] > 0.05 and REASONS[f][0]]
            downs = [REASONS[f][1] for f in sorted(FEATURES, key=lambda f: (p[f], f)) if p[f] < -0.05 and REASONS[f][1]]
            # preciosa: what she does well; malmostosa: what is missing; misteriosa: one of each
            v["reasons"] = (ups[:2] if v["label"] == "preciosa" else downs[:2] if v["label"] == "malmostosa"
                            else ups[:1] + downs[:1])
            before = label(score(r["prev"])) if "prev" in r else None
            v["before"] = before if before and before != v["label"] else None
        out.append(v)
    rank = {"preciosa": 0, "misteriosa": 1, "malmostosa": 2}
    out.sort(key=lambda v: (rank[v["label"]], -(v["her"] if v["her"] is not None else -1), -v["last"], v["id"]))
    return out
