# Malmostosa per Android

L'app nativa in Kotlin. Chat, statistiche e modello AI restano sul telefono: l'app non chiede nemmeno il permesso di usare internet.

## Installarla sul telefono

1. **Prepara il telefono** (sul Poco F3): Impostazioni › Info telefono › tocca 7 volte "Versione HyperOS". Poi Impostazioni aggiuntive › Opzioni sviluppatore e attiva:
   - **Debug USB**
   - **Installa via USB** (HyperOS chiede l'account Xiaomi)
2. Collega il telefono al PC e accetta la richiesta di debug che compare sul telefono.
3. Dalla cartella `android/` lancia:

```bash
./gradlew :app:installDebug
```

Se preferisci installarla a mano, l'APK è in `app/build/outputs/apk/debug/app-debug.apk`.

## Al primo avvio

1. **L'export**: su Instagram vai in Impostazioni › Centro gestione account › Le tue informazioni › Scarica le tue informazioni, formato **JSON**. Quando arriva, sceglilo nell'app. Se Instagram lo divide in più zip, scegli tutti gli zip.
2. **Il modello**: scarica **Gemma3-1B-IT** in formato `.litertlm` da <https://huggingface.co/litert-community/Gemma3-1B-IT>. Bisogna accedere e accettare la licenza di Gemma. Poi sceglilo nell'app. Al primo avvio l'app lo copia nella sua memoria privata, circa 530 MB.

Puoi saltare tutti e due i passi: l'app mostra un export di esempio, inventato. Per Analytics e Malmostose il modello non serve.

## Export successivi

Ogni export importato si aggiunge allo storico sul telefono, non lo sostituisce. Dopo il primo export completo basta scaricare da Instagram **solo «Messaggi», periodo «Ultimo mese»**: i messaggi già presenti non vengono contati due volte. Ogni tanto scarica anche **«Follower e seguiti»** (JSON o HTML) per aggiornare le Malmostose e vedere chi ha smesso di seguirti. Un elenco di follower molto più corto del precedente viene scartato, perché di solito vuol dire che l'export era limitato a un periodo.

Se qualcuno cambia username, la chat resta la stessa: la scheda mostra «prima: @vecchio». Tra due export di follower in JSON, i cambi di username si riconoscono dalla data del follow.

## Rispondere da Instagram

Tieni premuto un messaggio › **Condividi** › **Malmostosa**. Il testo arriva in Rispondi. Scegli il contatto e premi "Genera risposte".

## Sviluppo

| Comando | Cosa fa |
|---|---|
| `./gradlew :app:assembleDebug` | compila l'APK di debug (solo per processori arm64) |
| `./gradlew :app:testDebugUnitTest` | test sul PC: confronto dei numeri con la versione Python, motore delle risposte, archivio |
| `./gradlew :app:recordRoborazziDebug` | screenshot delle schermate vere, senza telefono, in `app/build/screenshots/` |

**Strumenti che rigenerano i file dalla web app** (dalla cartella del progetto):
- `python3 tools/build_android_assets.py`: dopo una modifica alla mascotte (`tools/build_mascot.py`), aggiorna i tracciati in Kotlin e l'icona dell'app.
- `python3 tools/make_android_fixture.py`: rigenera l'export di esempio, il file di test e i numeri di riferimento calcolati da `importer.py` e `analytics.py`.

**Come è organizzato il codice** (`app/src/main/java/com/malmostosa/`):

| Cartella | Contenuto |
|---|---|
| `core/` | Kotlin puro, testabile sul PC: lettore JSON, import dell'export, statistiche, esempi, ricerca BM25, profilo dello stile, valutatore delle risposte, archivio |
| `llm/` | involucro attorno a LiteRT-LM: prova prima la scheda grafica, se non va usa il processore |
| `ui/` | Compose: tema, logo a strass, mascotte, schermate |
| `AppViewModel.kt` | stato dell'app, import, modello, generazione delle risposte |
