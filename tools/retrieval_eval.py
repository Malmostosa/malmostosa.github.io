"""Does "find similar past exchanges and reuse my reply" work on my chats? Runs locally, nothing leaves the PC.

Setup (no leakage: the past never sees the future)
  - pairs: their turn (+ the 2 turns before it, as context) -> my reply within 6 h; label: did my reply get an
    answer within 24 h. Turns = consecutive text messages by the same person within 10 minutes.
  - test: pairs from the last 6 months of the export. Index: only pairs older than the test window,
    weighted by age (full weight up to 3 years, 0.1 after).
Methods compared (top-1 retrieved reply is the "suggestion")
  - random: a random reply from the index (weighted by age)   -- the floor
  - frequent: the single most common reply                     -- "always say ahah"
  - bm25: word overlap on their turn (what the app does today)
  - emb: embeddings of their turn
  - emb+ctx: embeddings of the context + their turn
  - emb+ctx+ok: among the 10 nearest, prefer replies that got an answer (and recent ones)
Scores, comparing the suggestion with what I actually replied
  - exact: same text after normalising (lowercase, no punctuation, laughs folded)
  - f1: word overlap (token F1)
  - sem: cosine similarity of the two replies (same embedding model: read it next to f1, not alone)
And: does "how often similar situations got an answer" predict whether this reply got one? (AUC)

Usage: python3 tools/retrieval_eval.py [export_dir]
Writes aggregate numbers to stdout and some examples to data/retrieval_examples.html (local only).
"""
import html
import json
import math
import os
import random
import re
import sys
from collections import Counter
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
import importer  # noqa: E402

H, DAY, YEAR = 3_600_000, 86_400_000, 365.25 * 86_400_000
SYS = re.compile(r"(mi piace|liked a message|reacted|ha reagito|unsent a message|ha annullato l'invio)", re.I)
TEST_MONTHS = 6


def turns_of(msgs, me):
    out = []
    for m in sorted(msgs, key=lambda m: m["timestamp_ms"]):
        txt = (m.get("content") or "").strip()
        if not txt or SYS.search(txt) or "share" in m:
            continue
        mine = m.get("sender_name") == me
        if out and out[-1]["mine"] == mine and m["timestamp_ms"] - out[-1]["end"] < 10 * 60000:
            out[-1]["text"] += "\n" + txt
            out[-1]["end"] = m["timestamp_ms"]
        else:
            out.append({"mine": mine, "text": txt, "start": m["timestamp_ms"], "end": m["timestamp_ms"]})
    return out


def build_pairs(d, counted):
    pairs = []
    for key, t in d["threads"].items():
        if len(t["participants"] - {d["me"]}) != 1:
            continue
        tt = turns_of(t["messages"], d["me"])
        for i in range(1, len(tt)):
            a, b = tt[i - 1], tt[i]
            if a["mine"] or not b["mine"] or b["start"] - a["end"] > 6 * H:
                continue
            nxt = tt[i + 1] if i + 1 < len(tt) else None
            pairs.append({
                "chat": key, "counted": key in counted, "ts": b["start"],
                "their": a["text"], "ctx": "\n".join(x["text"] for x in tt[max(0, i - 3):i - 1]),
                "mine": b["text"],
                "got": bool(nxt and not nxt["mine"] and nxt["start"] - b["end"] <= 24 * H),
            })
    return pairs


LAUGH = re.compile(r"\b(a?h+a+h+[ah]*|a+h+a+[ah]*|j+a+j+[aj]*|ahah\w*)\b")


def norm(s):
    s = LAUGH.sub("ahah", s.lower())
    return " ".join(re.findall(r"[a-zàèéìòù0-9']+|[^\sa-zàèéìòù0-9']", s))


def toks(s):
    return re.findall(r"[a-zàèéìòù0-9']+", norm(s))


def f1(a, b):
    ta, tb = Counter(toks(a)), Counter(toks(b))
    common = sum((ta & tb).values())
    if not ta or not tb:
        return float(ta == tb)
    if not common:
        return 0.0
    p, r = common / sum(ta.values()), common / sum(tb.values())
    return 2 * p * r / (p + r)


class BM25:
    def __init__(self, docs, k1=1.2, b=0.75):
        self.docs = [Counter(toks(d)) for d in docs]
        self.len = np.array([sum(d.values()) for d in self.docs], dtype=float)
        self.avg = self.len.mean() or 1
        df = Counter(w for d in self.docs for w in d)
        n = len(docs)
        self.idf = {w: math.log(1 + (n - c + 0.5) / (c + 0.5)) for w, c in df.items()}
        self.post = {}
        for i, d in enumerate(self.docs):
            for w, c in d.items():
                self.post.setdefault(w, []).append((i, c))
        self.k1, self.b = k1, b

    def scores(self, q):
        s = np.zeros(len(self.docs))
        for w in set(toks(q)):
            for i, c in self.post.get(w, []):
                s[i] += self.idf[w] * c * (self.k1 + 1) / (c + self.k1 * (1 - self.b + self.b * self.len[i] / self.avg))
        return s


def auc(scores, labels):
    pos = [s for s, l in zip(scores, labels) if l]
    neg = [s for s, l in zip(scores, labels) if not l]
    if not pos or not neg:
        return None
    wins = sum((p > n) + 0.5 * (p == n) for p in pos for n in neg)
    return wins / (len(pos) * len(neg))


def main():
    export_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "export"
    d = importer.load_export(export_dir)
    lab = json.loads((ROOT / "labels.json").read_text()) if (ROOT / "labels.json").exists() else {}
    counted = {c["id"] for c in d["contacts"] if lab.get(c["id"], c["gender"]["guess"] == "f")}
    pairs = build_pairs(d, counted)
    end = max(p["ts"] for p in pairs)
    cut = end - TEST_MONTHS * 30 * DAY
    index = [p for p in pairs if p["ts"] < cut]
    test = [p for p in pairs if p["ts"] >= cut]
    w = np.array([1.0 if (cut - p["ts"]) / YEAR < 3 else 0.1 for p in index])
    print(f"coppie: {len(pairs)} | indice (prima del {TEST_MONTHS}° mese da fine): {len(index)} | test: {len(test)} "
          f"(di cui nelle chat che contano: {sum(p['counted'] for p in test)})")

    from fastembed import TextEmbedding
    model = TextEmbedding("sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2")
    def embed(texts):
        v = np.array(list(model.embed(texts, batch_size=64)), dtype=np.float32)
        return v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-9)
    print("calcolo gli embeddings…", flush=True)
    E_their = embed([p["their"] for p in index])
    E_ctx = embed([(p["ctx"] + "\n" + p["their"]).strip() for p in index])
    Q_their = embed([p["their"] for p in test])
    Q_ctx = embed([(p["ctx"] + "\n" + p["their"]).strip() for p in test])
    R_index = embed([p["mine"] for p in index])
    R_test = embed([p["mine"] for p in test])
    bm25 = BM25([p["their"] for p in index])
    rng = random.Random(7)
    got_idx = np.array([p["got"] for p in index], dtype=float)
    most_common = Counter(norm(p["mine"]) for p in index).most_common(1)[0][0]
    freq_i = next(i for i, p in enumerate(index) if norm(p["mine"]) == most_common)

    methods = {
        "casuale (pesata per età)": lambda j: rng.choices(range(len(index)), weights=w)[0],
        f"la più frequente («{most_common}»)": lambda j: freq_i,
        "parole in comune (BM25, come oggi)": lambda j: int(np.argmax(bm25.scores(test[j]["their"]) * w)),
        "embeddings, suo messaggio": lambda j: int(np.argmax((E_their @ Q_their[j]) * w)),
        "embeddings, con contesto": lambda j: int(np.argmax((E_ctx @ Q_ctx[j]) * w)),
    }
    def emb_ok(j):
        s = (E_ctx @ Q_ctx[j]) * w
        top = np.argsort(-s)[:10]
        return int(max(top, key=lambda i: s[i] * (1.0 if index[i]["got"] else 0.85)))
    methods["embeddings + contesto + preferisci quelle con risposta"] = emb_ok

    rows = {}
    picks = {}
    for name, pick in methods.items():
        ex = f = sem = 0.0
        sel = []
        for j, p in enumerate(test):
            i = pick(j)
            sel.append(i)
            ex += norm(index[i]["mine"]) == norm(p["mine"])
            f += f1(index[i]["mine"], p["mine"])
            sem += float(R_index[i] @ R_test[j])
        n = len(test)
        rows[name] = (ex / n, f / n, sem / n)
        picks[name] = sel
    print(f"\n{'metodo':58} {'uguale':>7} {'parole':>7} {'senso':>7}")
    for name, (ex, f, sem) in rows.items():
        print(f"{name:58} {ex:7.1%} {f:7.2f} {sem:7.2f}")

    # do neighbours' outcomes predict this reply's outcome?
    labels = [p["got"] for p in test]
    nb = []
    for j in range(len(test)):
        s = (E_ctx @ Q_ctx[j]) * w
        top = np.argsort(-s)[:20]
        nb.append(float(np.average(got_idx[top], weights=np.maximum(s[top], 1e-6))))
    chat_rate = {}
    for p in index:
        chat_rate.setdefault(p["chat"], []).append(p["got"])
    base = np.mean(got_idx)
    hist = [np.mean(chat_rate[p["chat"]]) if p["chat"] in chat_rate else base for p in test]
    print(f"\nrisposte del test che hanno ricevuto risposta: {np.mean(labels):.0%}")
    print(f"AUC «situazioni simili hanno avuto risposta»: {auc(nb, labels):.2f}")
    print(f"AUC «questa persona di solito risponde» (storico della chat): {auc(hist, labels):.2f}")
    print(f"AUC combinati (media): {auc([(a + b) / 2 for a, b in zip(nb, hist)], labels):.2f}")

    # examples for the owner to read, local file only
    best = "embeddings + contesto + preferisci quelle con risposta"
    rng2 = random.Random(1)
    sample = rng2.sample(range(len(test)), min(40, len(test)))
    out = ["<meta charset=utf-8><title>Prova: risposte ritrovate</title><style>body{font:14px system-ui;max-width:900px;margin:2em auto}"
           "td{vertical-align:top;padding:6px;border-bottom:1px solid #ddd;white-space:pre-wrap}</style>"
           "<h1>Risposte ritrovate (ultimi 6 mesi, tenuti da parte)</h1><p>Solo su questo PC. Colonne: il suo messaggio · cosa hai risposto davvero · "
           "cosa propone la ricerca (BM25) · cosa propone (embeddings + contesto + risposta).</p><table>"]
    for j in sample:
        p = test[j]
        a, b = index[picks["parole in comune (BM25, come oggi)"][j]], index[picks[best][j]]
        out.append("<tr>" + "".join(f"<td>{html.escape(x)}</td>" for x in (p["their"], p["mine"], a["mine"], b["mine"])) + "</tr>")
    (ROOT / "data").mkdir(exist_ok=True)
    (ROOT / "data" / "retrieval_examples.html").write_text("".join(out) + "</table>", encoding="utf-8")
    print("\nesempi: data/retrieval_examples.html")


if __name__ == "__main__":
    os.environ.setdefault("HF_HUB_OFFLINE", "1")   # the model is already on this PC: no download
    main()
