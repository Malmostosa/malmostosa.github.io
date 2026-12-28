
## Addestrare il modello su Kaggle

Esce dal PC solo il dataset, già pseudonimizzato. Le statistiche e l'app restano sul telefono.

1. `python3 tools/make_dataset.py` crea `data/kaggle/train.jsonl`, `eval.jsonl` e `sample.txt`.
2. Leggi `sample.txt`: contiene 60 coppie a caso, cioè quello che vedrà Kaggle. Se trovi un nome o un posto da togliere, aggiungilo e rigenera.
3. Su Kaggle carica **solo** `train.jsonl` ed `eval.jsonl` come dataset **privato**. Accetta la licenza di Gemma 3 su Kaggle Models.
4. Importa `kaggle/malmostosa_lora.ipynb`. Aggiungi come input il dataset e `google/gemma-3` → `gemma-3-1b-it`. Scegli GPU T4 e Internet on, poi Run All.
5. Guarda `confronto.html` (base vs addestrato) e scarica `lora-adapter` (piccolo) e, se serve, il modello unito.

La conversione in `.litertlm` per il telefono è il passo successivo e non è ancora pronta.
