"""Writes kaggle/malmostosa_lora.ipynb: LoRA fine-tune of Gemma 3 1B on data/kaggle/{train,eval}.jsonl.

Kept as a script so the notebook stays readable in diffs. Run: python3 tools/make_kaggle_notebook.py
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

INTRO = """# Malmostosa: Gemma 3 1B che risponde come te

Prima di eseguire:
1. **Dati**: carica la cartella `data/kaggle` (solo `train.jsonl` e `eval.jsonl`) come dataset Kaggle **privato**, poi *Add Input* qui.
2. **Modello**: apri la pagina di Gemma 3 su Kaggle Models e accetta la licenza, poi *Add Input* → `google/gemma-3` → Transformers → `gemma-3-1b-it`.
3. **Impostazioni**: Accelerator = GPU T4 (o P100), Internet = on (serve solo per `pip`).

Cosa fa: misura quanto il modello di base «indovina» le tue risposte (eval loss), addestra un LoRA, rimisura,
genera risposte per 30 messaggi di prova (base vs addestrato) in `confronto.html`, salva il modello unito in `/kaggle/working/malmostosa-gemma3-1b`.
T4 e P100 non hanno bf16 e Gemma 3 in fp16 va in overflow: si addestra in fp32 (1B ci sta comodo in 16 GB)."""

CELLS = [
    ("md", INTRO),
    ("code", """!pip install -q -U "transformers>=4.50" "peft>=0.14" accelerate"""),
    ("code", """import glob, json, math, os, random, html
import torch
from datasets import Dataset
from transformers import AutoTokenizer, AutoModelForCausalLM, Trainer, TrainingArguments, DataCollatorForSeq2Seq
from peft import LoraConfig, get_peft_model

def find(name):
    hits = glob.glob(f"/kaggle/input/**/{name}", recursive=True)
    assert hits, f"{name} non trovato: hai aggiunto il dataset con Add Input?"
    return hits[0]

TRAIN, EVAL = find("train.jsonl"), find("eval.jsonl")
MODEL = os.path.dirname(find("tokenizer.json"))   # the Gemma 3 1B input
print(TRAIN, EVAL, MODEL, torch.cuda.get_device_name(0))
read = lambda p: [json.loads(l) for l in open(p, encoding="utf-8")]
train_rows, eval_rows = read(TRAIN), read(EVAL)
print(len(train_rows), "train |", len(eval_rows), "eval")"""),
    ("code", """tok = AutoTokenizer.from_pretrained(MODEL)
model = AutoModelForCausalLM.from_pretrained(MODEL, torch_dtype=torch.float32, attn_implementation="eager").cuda()
MAX_LEN = 256

def encode(row):
    # loss only on my reply: the prompt part is masked with -100
    prompt = tok.apply_chat_template(row["messages"][:1], tokenize=False, add_generation_prompt=True)
    full = tok.apply_chat_template(row["messages"], tokenize=False)
    p_ids = tok(prompt, add_special_tokens=False)["input_ids"]
    ids = tok(full, add_special_tokens=False)["input_ids"][:MAX_LEN]
    labels = [-100] * min(len(p_ids), len(ids)) + ids[len(p_ids):]
    return {"input_ids": ids, "attention_mask": [1] * len(ids), "labels": labels}

train_ds = Dataset.from_list(train_rows).map(encode, remove_columns=["messages"])
eval_ds = Dataset.from_list(eval_rows).map(encode, remove_columns=["messages"])
train_ds = train_ds.filter(lambda r: any(l != -100 for l in r["labels"]))
eval_ds = eval_ds.filter(lambda r: any(l != -100 for l in r["labels"]))
print(tok.decode(train_ds[0]["input_ids"]))"""),
    ("code", """random.seed(0)
SAMPLE = random.sample(eval_rows, 30)

@torch.no_grad()
def replies(m, rows, n=1):
    m.eval(); out = []
    for r in rows:
        prompt = tok.apply_chat_template(r["messages"][:1], tokenize=False, add_generation_prompt=True)
        x = tok(prompt, add_special_tokens=False, return_tensors="pt").to("cuda")
        y = m.generate(**x, max_new_tokens=60, do_sample=True, temperature=0.8, top_p=0.95, top_k=40)
        out.append(tok.decode(y[0, x["input_ids"].shape[1]:], skip_special_tokens=True).strip())
    return out

collator = DataCollatorForSeq2Seq(tok, padding=True, label_pad_token_id=-100)
def eval_loss(m):
    t = Trainer(model=m, args=TrainingArguments("/tmp/e", per_device_eval_batch_size=8, report_to=[]),
                eval_dataset=eval_ds, data_collator=collator)
    return t.evaluate()["eval_loss"]

base_loss = eval_loss(model)
base_out = replies(model, SAMPLE)
print(f"base: eval loss {base_loss:.3f} (perplexity {math.exp(base_loss):.1f})")"""),
    ("code", """lora = LoraConfig(r=16, lora_alpha=32, lora_dropout=0.05, task_type="CAUSAL_LM",
                  target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"])
model = get_peft_model(model, lora)
model.print_trainable_parameters()

args = TrainingArguments(
    "/kaggle/working/run", num_train_epochs=3, learning_rate=2e-4, lr_scheduler_type="cosine", warmup_ratio=0.05,
    per_device_train_batch_size=8, gradient_accumulation_steps=2, per_device_eval_batch_size=8,
    eval_strategy="epoch", save_strategy="epoch", save_total_limit=1, load_best_model_at_end=True,
    metric_for_best_model="eval_loss", logging_steps=20, report_to=[], seed=0)
trainer = Trainer(model=model, args=args, train_dataset=train_ds, eval_dataset=eval_ds, data_collator=collator)
trainer.train()
for h in trainer.state.log_history:
    if "eval_loss" in h: print(f"epoca {h['epoch']:.0f}: eval loss {h['eval_loss']:.3f}")"""),
    ("code", """tuned_loss = trainer.evaluate()["eval_loss"]
tuned_out = replies(model, SAMPLE)
print(f"eval loss: base {base_loss:.3f} -> addestrato {tuned_loss:.3f} "
      f"(perplexity {math.exp(base_loss):.1f} -> {math.exp(tuned_loss):.1f})")

e = lambda s: html.escape(s).replace("\\n", "<br>")
rows = "".join(f"<tr><td>{e(r['messages'][0]['content'].split(chr(10)*2, 1)[1])}</td><td>{e(r['messages'][1]['content'])}</td>"
               f"<td>{e(b)}</td><td>{e(t)}</td></tr>" for r, b, t in zip(SAMPLE, base_out, tuned_out))
open("/kaggle/working/confronto.html", "w", encoding="utf-8").write(
    "<meta charset=utf-8><style>body{font:14px system-ui;max-width:1000px;margin:2em auto}td{vertical-align:top;"
    "padding:6px;border-bottom:1px solid #ddd}</style>"
    f"<h1>Base vs addestrato</h1><p>eval loss {base_loss:.3f} → {tuned_loss:.3f}</p>"
    "<table><tr><th>lei</th><th>tu, davvero</th><th>Gemma base</th><th>Gemma addestrata</th></tr>" + rows + "</table>")
for r, t in list(zip(SAMPLE, tuned_out))[:8]:
    print("LEI:", r["messages"][0]["content"].split("\\n\\n", 1)[1][:80].replace("\\n", " / "))
    print("TU: ", r["messages"][1]["content"][:80].replace("\\n", " / "))
    print("AI: ", t[:80].replace("\\n", " / "), "\\n")"""),
    ("md", """## Salva il modello unito
Il LoRA viene fuso nei pesi: esce un normale modello Hugging Face in safetensors (circa 4 GB in fp32),
da convertire poi in `.litertlm` per il telefono. Scaricalo dalla tab *Output* oppure salva la versione del notebook."""),
    ("code", """OUT = "/kaggle/working/malmostosa-gemma3-1b"
merged = model.merge_and_unload()
merged.save_pretrained(OUT, safe_serialization=True)
tok.save_pretrained(OUT)
model.save_pretrained("/kaggle/working/lora-adapter")   # small (~50 MB), enough to redo the merge later
!du -sh {OUT} /kaggle/working/lora-adapter"""),
]


def main():
    cells = []
    for kind, src in CELLS:
        c = {"cell_type": "markdown" if kind == "md" else "code", "metadata": {}, "source": src.splitlines(True)}
        if kind == "code":
            c.update(outputs=[], execution_count=None)
        cells.append(c)
    nb = {"cells": cells, "nbformat": 4, "nbformat_minor": 5, "metadata": {
        "kernelspec": {"name": "python3", "display_name": "Python 3", "language": "python"},
        "language_info": {"name": "python"},
        "kaggle": {"accelerator": "gpu", "isInternetEnabled": True}}}
    out = ROOT / "kaggle" / "malmostosa_lora.ipynb"
    out.parent.mkdir(exist_ok=True)
    out.write_text(json.dumps(nb, ensure_ascii=False, indent=1), encoding="utf-8")
    print(out)


if __name__ == "__main__":
    main()
