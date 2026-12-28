"""Investment index, first pass: which measurable behaviours in a 2-week window predict that she keeps writing?

Runs locally on the export. Nothing leaves the PC.
  - units: 2-week windows of a chat that counts (labels.json, else the gender guess), with at least one message;
  - descriptors for her and for me in the window, plus hers compared with her own habit (earlier windows);
  - outcome A: she writes again in the 30 days after the window; outcome B: someone proposes to meet in the 60 days after;
  - weights: logistic regression fit on windows ending before the last 7 months, measured on the 6 months after
    (the last month is left out: its outcome is not known yet); compared with one-number baselines.
Usage: python3 tools/investment.py [export_dir] [years=4]
"""
import json
import math
import re
import statistics
import sys
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
import importer  # noqa: E402
from analytics import DATE, LIKE_CLOSES_MS, SYSTEM  # noqa: E402

H = 3_600_000
DAY = 24 * H
WIN = 14 * DAY
NEW_CONV = 6 * H
REPLY = 24 * H
QUESTION = re.compile(r"\?")


def side_features(msgs, mine, convs, likes_in, likes_closing):
    """Descriptors of one side in a window. msgs: the window's messages (both sides), in order."""
    own = [m for m in msgs if m["mine"] == mine]
    texts = [m["text"] for m in own if m["text"]]
    words = [len(t.split()) for t in texts]
    delays = [(b["ts"] - a["ts"]) / 60000 for a, b in zip(msgs, msgs[1:])
              if b["mine"] == mine and a["mine"] != mine and b["ts"] - a["ts"] <= REPLY]
    n = len(own)
    return {
        "messaggi": math.log1p(n),
        "parole_per_msg": statistics.mean(words) if words else 0.0,
        "risposte_corte": (sum(w <= 3 for w in words) / len(words)) if words else 0.0,
        "domande": math.log1p(sum(bool(QUESTION.search(t)) for t in texts)),
        "minuti_risposta": math.log1p(statistics.median(delays)) if delays else math.log1p(24 * 60),
        "riapre": sum(c[0]["mine"] == mine for c in convs) / len(convs) if convs else 0.0,
        "chiude": sum(c[-1]["mine"] == mine for c in convs) / len(convs) if convs else 0.0,
        "condivisioni": math.log1p(sum(m["share"] for m in own)),
        "media": math.log1p(sum((not m["text"]) and not m["share"] for m in own)),
        "storie": math.log1p(sum(m["story"] for m in own)),
        "proposte": float(any(m["text"] and DATE.search(m["text"]) for m in own)),
        "like_in_chat": math.log1p(likes_in),
        "like_che_chiudono": math.log1p(likes_closing),
    }


def windows(chat, end):
    msgs = chat["msgs"]
    if not msgs:
        return
    likes = chat["likes"]
    t0 = msgs[0]["ts"]
    k = 0
    hist = []   # her earlier windows: her habit
    while t0 + (k + 1) * WIN <= end:
        a, b = t0 + k * WIN, t0 + (k + 1) * WIN
        k += 1
        w = [m for m in msgs if a <= m["ts"] < b]
        if not w:
            continue
        convs, cur = [], []
        for m in w:
            if cur and m["ts"] - cur[-1]["ts"] >= NEW_CONV:
                convs.append(cur); cur = []
            cur.append(m)
        convs.append(cur)
        times = [m["ts"] for m in msgs]
        lw = [x for x in likes if a <= x < b]
        closing = sum(1 for x in lw if not any(x < t <= x + LIKE_CLOSES_MS for t in times))
        her = side_features(w, False, convs, len(lw) - closing, closing)
        me = side_features(w, True, convs, 0, 0)
        rel = {}
        if hist:
            for f in ("messaggi", "minuti_risposta", "parole_per_msg"):
                rel[f"vs_abitudine_{f}"] = her[f] - statistics.mean(h[f] for h in hist[-6:])
        hist.append(her)
        yield {
            "chat": chat["id"], "start": a, "end": b, "her": her, "me": me, "rel": rel,
            "her_share": sum(not m["mine"] for m in w) / len(w),
            "writes_30d": any((not m["mine"]) and b <= m["ts"] < b + 30 * DAY for m in msgs),
            "meet_60d": any(m["text"] and DATE.search(m["text"]) and b <= m["ts"] < b + 60 * DAY for m in msgs),
        }


def auc(scores, labels):
    pos = [s for s, l in zip(scores, labels) if l]; neg = [s for s, l in zip(scores, labels) if not l]
    if not pos or not neg:
        return float("nan")
    order = sorted(scores)
    rank = {}
    for i, s in enumerate(order):
        rank.setdefault(s, []).append(i + 1)
    r = sum(statistics.mean(rank[s]) for s in pos)
    return (r - len(pos) * (len(pos) + 1) / 2) / (len(pos) * len(neg))


def main():
    export_dir = Path(sys.argv[1]) if len(sys.argv) > 1 and not sys.argv[1].isdigit() else ROOT / "export"
    years = int(next((a for a in sys.argv[1:] if a.isdigit()), 4))
    d = importer.load_export(export_dir)
    me = d["me"]
    lab = json.loads((ROOT / "labels.json").read_text()) if (ROOT / "labels.json").exists() else {}
    counted = {c["id"] for c in d["contacts"] if lab.get(c["id"], c["gender"]["guess"] == "f")}
    end = d["export_end"]
    chats = []
    for k, t in d["threads"].items():
        if k not in counted or len(t["participants"] - {me}) != 1:
            continue
        msgs = [{"ts": m["timestamp_ms"], "mine": m.get("sender_name") == me,
                 "text": (m.get("content") or "") if not SYSTEM.search(m.get("content") or "") else "",
                 "share": "share" in m, "story": "/stories/" in ((m.get("share") or {}).get("link") or "")}
                for m in sorted(t["messages"], key=lambda m: m["timestamp_ms"])]
        chats.append({"id": k, "msgs": msgs, "likes": t.get("likes", [])})

    rows = [w for c in chats for w in windows(c, end) if w["end"] >= end - years * 365 * DAY]
    rows = [w for w in rows if w["end"] <= end - 30 * DAY]            # outcome known
    cut = end - 7 * 30 * DAY
    train = [w for w in rows if w["end"] < cut]
    test = [w for w in rows if w["end"] >= cut]
    feats = sorted(rows[0]["her"]) + ["quota_sua"] + [f"vs_abitudine_{f}" for f in ("messaggi", "minuti_risposta", "parole_per_msg")]

    def vec(w):
        return [w["her"][f] for f in sorted(w["her"])] + [w["her_share"]] + [w["rel"].get(f"vs_abitudine_{f}", 0.0) for f in ("messaggi", "minuti_risposta", "parole_per_msg")]

    print(f"chat che contano: {len(chats)} | finestre di 2 settimane (ultimi {years} anni, esito noto): {len(rows)}"
          f" | per stimare: {len(train)} | per verificare (ultimi 6 mesi): {len(test)}")
    from sklearn.linear_model import LogisticRegression
    from sklearn.preprocessing import StandardScaler
    for outcome, label in (("writes_30d", "lei ti scrive nei 30 giorni dopo"), ("meet_60d", "proposta di vedersi nei 60 giorni dopo")):
        Xtr = np.array([vec(w) for w in train]); ytr = np.array([w[outcome] for w in train])
        Xte = np.array([vec(w) for w in test]); yte = np.array([w[outcome] for w in test])
        sc = StandardScaler().fit(Xtr)
        m = LogisticRegression(C=float(__import__("os").environ.get("C", "0.5")), max_iter=2000).fit(sc.transform(Xtr), ytr)
        p = m.predict_proba(sc.transform(Xte))[:, 1]
        print(f"\n== esito: {label} | frequenza: stima {ytr.mean():.0%}, verifica {yte.mean():.0%}")
        print(f"AUC indice completo: {auc(list(p), list(yte)):.2f}")
        for name, f in (("solo quanti messaggi scrive", lambda w: w["her"]["messaggi"]),
                        ("solo tempo di risposta (più veloce = meglio)", lambda w: -w["her"]["minuti_risposta"]),
                        ("solo quota dei messaggi sua", lambda w: w["her_share"])):
            print(f"AUC {name}: {auc([f(w) for w in test], list(yte)):.2f}")
        coefs = sorted(zip(feats, m.coef_[0]), key=lambda x: -abs(x[1]))
        print("pesi (su scala standard, + = aiuta):", ", ".join(f"{n} {c:+.2f}" for n, c in coefs))
        if outcome == "writes_30d":
            # calibration and how the three labels would split
            bins = [(0, .3, "malmostosa (<30%)"), (.3, .7, "misteriosa (30-70%)"), (.7, 1.01, "preciosa (>70%)")]
            for lo, hi, name in bins:
                sel = (p >= lo) & (p < hi)
                if sel.any():
                    print(f"  {name:22} finestre {sel.mean():5.0%}  poi lei scrive davvero: {yte[sel].mean():.0%}")
            # my index: the same weights applied to what I do
            mine = np.array([[w["me"][f] for f in sorted(w["me"])] + [1 - w["her_share"]] + [0.0, 0.0, 0.0] for w in test])
            pm = m.predict_proba(sc.transform(mine))[:, 1]
            print(f"  indice medio: lei {p.mean() * 100:.0f}, tu {pm.mean() * 100:.0f} (stessi pesi applicati a quello che fai tu)")


if __name__ == "__main__":
    main()
