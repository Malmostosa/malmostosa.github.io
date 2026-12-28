"""Builds the fine-tuning dataset for Kaggle: their message -> my reply, pseudonymised.

Only this dataset leaves the PC (uploaded as a *private* Kaggle dataset). It contains:
  - pairs from 1:1 chats marked "conta" (labels.json, else the gender guess), my reply within 6 h;
  - links, emails, phone numbers, @handles and people's names replaced by [link] [email] [numero] [utente] [nome];
  - recent pairs at full weight; pairs older than --full-years kept at 1 in 10 (deterministic);
  - the last --eval pairs in time go to eval.jsonl, the rest to train.jsonl.
Format = what the app sends to the model: user turn = SYSTEM + their message, model turn = my reply.

Usage: python3 tools/make_dataset.py [export_dir] [--out data/kaggle] [--full-years 3] [--eval 300] [--all-chats]
Then read data/kaggle/sample.txt before uploading: it is what Kaggle will see.
"""
import argparse
import hashlib
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(ROOT / "tools"))
import importer  # noqa: E402
from retrieval_eval import turns_of  # noqa: E402

# Keep in sync with the app (the fine-tuned model is prompted exactly like this).
SYSTEM = "Rispondi come faresti tu in una chat su Instagram: breve, nel tuo stile."
H, YEAR = 3_600_000, 365.25 * 86_400_000

URL = re.compile(r"(https?://\S+|www\.\S+|\b\S+\.(com|it|net|org|ly|me|io)(/\S*)?\b)", re.I)
EMAIL = re.compile(r"\b[\w.+-]+@[\w-]+\.[\w.]+\b")
PHONE = re.compile(r"(?<!\w)(\+?\d[\d \-./]{6,}\d)(?!\w)")
HANDLE = re.compile(r"(?<!\w)@[\w.]{2,30}")
WORD = re.compile(r"[^\W\d_]{3,}", re.U)
# words that show up in display names but are ordinary words in chat (seen on the real export)
NOT_NAMES = {"utente", "instagram", "account", "chiamami", "figura", "latina", "rosso", "italia", "fuck", "ntn",
             "barba", "villa", "official", "the", "real", "page", "love", "baby"}


def fold(s):
    return unicodedata.normalize("NFKC", s).lower()


def name_set(d, threads):
    """First/last-name tokens of all people, minus words that look common (used in >3% of chats)."""
    raw = set()
    for c in d["contacts"]:
        for part in (c.get("name") or "", *(c.get("alias") or [])):
            raw |= {fold(w) for w in WORD.findall(part)}
    raw -= NOT_NAMES
    mine = {fold(w) for w in WORD.findall(d["me"] or "")} - NOT_NAMES
    spread = Counter()
    for t in threads:
        seen = set()
        for m in t["messages"]:
            seen |= {fold(w) for w in WORD.findall(m.get("content") or "")} & raw
        spread.update(seen)
    limit = max(5, 0.03 * len(threads))
    return {w for w in raw if spread[w] <= limit} | mine   # my own name: always, it is in many chats


def pseudonymise(text, names, name_re):
    text = EMAIL.sub("[email]", text)
    text = URL.sub("[link]", text)
    text = HANDLE.sub("[utente]", text)
    text = PHONE.sub("[numero]", text)
    if names:
        text = name_re.sub(lambda m: "[nome]" if fold(m.group(0)) in names else m.group(0), text)
    return text


def keep_old(chat, ts):
    """1 in 10, stable across runs."""
    return int(hashlib.sha1(f"{chat}:{ts}".encode()).hexdigest(), 16) % 10 == 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("export_dir", nargs="?", default=str(ROOT / "export"))
    ap.add_argument("--out", default=str(ROOT / "data" / "kaggle"))
    ap.add_argument("--full-years", type=float, default=3)
    ap.add_argument("--eval", type=int, default=300)
    ap.add_argument("--all-chats", action="store_true", help="also chats not marked 'conta'")
    a = ap.parse_args()

    d = importer.load_export(Path(a.export_dir))
    lab = json.loads((ROOT / "labels.json").read_text()) if (ROOT / "labels.json").exists() else {}
    counted = {c["id"] for c in d["contacts"] if lab.get(c["id"], c["gender"]["guess"] == "f")}
    threads = {k: t for k, t in d["threads"].items() if len(t["participants"] - {d["me"]}) == 1}
    names = name_set(d, list(threads.values()))
    name_re = WORD

    pairs = []
    for key, t in threads.items():
        if not a.all_chats and key not in counted:
            continue
        tt = turns_of(t["messages"], d["me"])
        for i in range(1, len(tt)):
            x, y = tt[i - 1], tt[i]
            if x["mine"] or not y["mine"] or y["start"] - x["end"] > 6 * H:
                continue
            their, mine = pseudonymise(x["text"], names, name_re), pseudonymise(y["text"], names, name_re)
            if len(mine) > 400 or len(their) > 600 or not re.search(r"\w", re.sub(r"\[\w+\]", "", mine)):
                continue
            pairs.append({"chat": key, "ts": y["start"], "their": their, "mine": mine})

    end = max(p["ts"] for p in pairs)
    kept = [p for p in pairs if (end - p["ts"]) / YEAR < a.full_years or keep_old(p["chat"], p["ts"])]
    kept.sort(key=lambda p: p["ts"])
    train, ev = kept[:-a.eval], kept[-a.eval:]

    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, rows in (("train", train), ("eval", ev)):
        with open(out / f"{name}.jsonl", "w", encoding="utf-8") as f:
            for p in rows:
                f.write(json.dumps({"messages": [
                    {"role": "user", "content": f"{SYSTEM}\n\n{p['their']}"},
                    {"role": "assistant", "content": p["mine"]},
                ]}, ensure_ascii=False) + "\n")
    with open(out / "sample.txt", "w", encoding="utf-8") as f:
        import random
        for p in random.Random(3).sample(kept, min(60, len(kept))):
            f.write(f"LEI: {p['their']}\nTU:  {p['mine']}\n\n")

    recent = sum((end - p["ts"]) / YEAR < a.full_years for p in kept)
    print(f"coppie trovate: {len(pairs)} | tenute: {len(kept)} ({recent} recenti, {len(kept) - recent} vecchie 1 su 10)")
    print(f"train: {len(train)} | eval: {len(ev)} (le ultime in ordine di tempo)")
    print(f"nomi sostituiti con [nome]: {len(names)} parole diverse")
    text = "".join(p["their"] + p["mine"] for p in kept)
    for tag in ("[link]", "[email]", "[numero]", "[utente]", "[nome]"):
        print(f"  {tag}: {text.count(tag)}")
    print(f"file: {out}/train.jsonl, eval.jsonl, sample.txt (leggilo prima di caricare)")


if __name__ == "__main__":
    main()
