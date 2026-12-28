# Malmostosa per Android: piano

Riscrivere l'app in Kotlin perché tutto (chat, statistiche, modello AI) stia sul telefono.
Telefono di riferimento: **Poco F3** (Snapdragon 870, 6–8 GB di RAM, Android 13 / HyperOS 1, ultimo aggiornamento ufficiale).

## 1. Obiettivo

- Lo stesso prodotto della versione web, ma nativo:
  - **Rispondi**: incolli o condividi un messaggio, ricevi 3 risposte nel tuo stile, in ordine di probabilità di risposta
  - **Analytics**: le statistiche delle tue chat
  - **Malmostose**: chi segui ma non ti segue
- **Nessun dato esce dal telefono.** L'app non chiede nemmeno il permesso di accesso a internet.
- **Stessa identità visiva**: nero e rosa, gli strass, i font delle magliette, la mascotte con le sue espressioni, il tema chiaro e quello scuro.

**Cosa non è previsto:**
- inviare messaggi su Instagram (l'app suggerisce soltanto)
- leggere le notifiche
- account o sincronizzazione su cloud

## 2. Scelte tecniche

| Cosa | Scelta | Perché |
|---|---|---|
| Linguaggio | Kotlin | nativo, ed è il linguaggio della libreria che fa girare il modello |
| Interfaccia | Jetpack Compose con un tema Material 3 personalizzato | permette di rifare fedelmente lo stile della web app |
| Navigazione | Navigation Compose, con tre sezioni in una barra in basso | è lo schema che ci si aspetta su un telefono |
| Database | Room (SQLite) | le statistiche diventano interrogazioni al database e non serve tenere tutto in memoria |
| Lettura JSON | lettura a flusso con `android.util.JsonReader` | i file dei messaggi possono essere enormi |
| Modello AI | LiteRT-LM con Gemma 3 1B compresso (circa 530 MB) | è la soluzione supportata da Google; Gemini Nano sul F3 non c'è |
| Versione minima | Android 13 (API 33); compilazione per API 36 | copre il F3. Il minimo richiesto da LiteRT-LM è **da verificare** |
| Compilazione | Gradle 9.8.1 e Android SDK, già sul PC | si compila da qui senza Android Studio. Java 25 potrebbe non andare bene con il plugin Android: se serve si aggiunge Java 21 |

**Il file del modello non lo scarica l'app.** Lo scarichi tu una volta da Hugging Face, perché bisogna accettare la licenza di Gemma, e poi lo scegli dall'app con il selettore dei file. Così l'app resta davvero senza internet.

## 3. Struttura del codice

```
android/
  app/src/main/java/.../malmostosa/
    ui/          tema (colori, font, spaziature), componenti, mascotte
    ui/reply/    schermata Rispondi
    ui/stats/    Analytics e i grafici disegnati con Canvas
    ui/malm/     Malmostose
    ui/setup/    primo avvio: import dell'export e scelta del modello
    data/        database Room, import dello zip, correzione degli accenti
    stats/       calcolo delle statistiche (porting di analytics.py)
    reply/       ricerca degli esempi, costruzione del prompt, generazione, punteggio
    llm/         involucro attorno a LiteRT-LM
  app/src/test/  test sul PC: lettura dell'export e statistiche, confrontate con la versione Python
```

L'app Python attuale resta nel progetto come **riferimento**: gli stessi dati devono dare gli stessi numeri.

## 4. Dati

### Import
1. **"Importa export"** apre il selettore dei file di Android. Si possono scegliere uno o più zip, perché gli export grandi arrivano divisi.
2. Lo zip si legge **senza estrarlo**. Dei file JSON contano solo:
   - `followers_*.json` e `following.json`
   - `messages/inbox/*/message_*.json`
3. Ogni testo passa per la **correzione degli accenti**, la stessa logica della versione Python: si reinterpretano i caratteri come byte e si rileggono come UTF-8.
4. Durante l'import si vede una barra di avanzamento. L'import gira in un `WorkManager`, quindi non si interrompe se esci dall'app.
5. Un nuovo import **sostituisce** chat e follower, ma **conserva le foto dei follower** degli import precedenti (vedi sotto).

### Tabelle
- `contact`: id della chat, nome, nome utente
- `message`: chat, chi l'ha scritto (tu o l'altro), orario, testo, se è un contenuto condiviso
- `follow_snapshot`: data dell'import, nome utente, se ti segue o lo segui tu
- `reply_example`: le coppie "messaggio ricevuto → tua risposta", con l'esito (ti hanno risposto? dopo quanto?). È calcolata una volta dopo l'import.

### Novità rispetto alla web app
Ogni import salva la lista dei follower di quel giorno. Dal secondo import in poi si può mostrare **chi ha smesso di seguirti** davvero, non solo chi non ti ricambia.

## 5. Statistiche

Il porting di `analytics.py` dà gli stessi numeri:
- messaggi al mese
- quando scrivi (giorno × ora)
- con chi parli di più
- chi inizia le conversazioni, con almeno 6 ore di silenzio prima
- tempi di risposta, entro 24 ore
- chat lasciate in sospeso
- le tue parole ed emoji più usate

Le statistiche di ogni contatto (quante volte ti risponde, dopo quanto) restano uguali. Le ultime 2 settimane dell'export restano fuori dal calcolo.

**Verifica:** uno script Python genera da `demo.py` un risultato di riferimento in JSON, con una data fissa al posto di "adesso". I test in Kotlin leggono lo stesso export finto e confrontano i numeri. Per farlo `demo.py` deve accettare una data fissa: è una piccola modifica.

## 6. Interfaccia

**Sezioni** (barra in basso): Rispondi · Analytics · Malmostose. Le impostazioni si aprono dall'icona in alto: tema, import, modello, cancella i dati.

**Tema:**
- i colori della web app diventano due schemi, scuro e chiaro, più "come il sistema"
- la scala delle spaziature resta la stessa (4, 8, 12, 16, 24, 32, 48, 64)
- i font sono gli stessi file della web app (licenza OFL), messi dentro l'app

**Elementi da rifare:**
- **Logo a strass**: testo disegnato con un pennello a puntini sfalsati
- **Pulsante con colature**: disegnate sotto il pulsante
- **Mascotte**:
  - uno script converte `mascotte.svg` in codice Kotlin (`ImageVector`): sagoma, corpo, viso imbronciato e viso sorridente
  - si appoggia al messaggio in Rispondi, sta seduta sui numeri in Analytics ed è più grande in Malmostose
  - si ridisegna mentre il modello lavora e sorride quando le risposte sono pronte
- **Grafici**: disegnati con Canvas, senza librerie esterne. Gli stessi colori già verificati per il daltonismo, con un dettaglio che compare toccando il grafico.

**Primo avvio:** benvenuto con la mascotte → importa l'export → scegli il file del modello (si può saltare: Analytics e Malmostose funzionano anche senza).

## 7. Rispondere

**Da Instagram:** l'app compare nel menu "Condividi" quando si condivide del testo. Si apre Rispondi con il messaggio già inserito; tu scegli il contatto, e l'app ti propone per primi quelli con cui hai scritto di recente.

**Come nascono le risposte:**
1. **Esempi**: l'app cerca 6–8 situazioni simili in cui hai già risposto, preferendo quelle con lo stesso contatto. All'inizio la ricerca è per parole in comune (BM25), che è veloce e non serve un secondo modello. Se non basta, si passa a un modello che confronta il significato dei testi.
2. **Profilo del tuo stile**: è calcolato dai tuoi messaggi (lunghezza media, emoji, maiuscole, parole ricorrenti) e va dentro il prompt.
3. **Generazione**: Gemma scrive 4 proposte. Si vedono comparire man mano, insieme ai secondi trascorsi.
4. **Punteggio**: un piccolo modello di valutazione (regressione logistica) è addestrato sul telefono subito dopo l'import, sulle tue coppie messaggio → risposta. Guarda:
   - se la risposta finisce con una domanda
   - quanto è lunga rispetto al messaggio ricevuto
   - emoji e contenuti condivisi
   - l'orario
   - quanto ti risponde di solito quel contatto

   Mostra le 3 proposte migliori, ciascuna con la percentuale e il motivo.
5. **Verifica onesta**: il 20% delle conversazioni resta fuori dall'addestramento. Il valutatore deve fare meglio della regola "aggiungi sempre una domanda", altrimenti l'app lo dice invece di mostrare percentuali senza fondamento.

## 8. Privacy

- Nel manifest dell'app non c'è il permesso di accesso a internet.
- Il backup automatico su Google è disattivato per il database (`allowBackup=false` e regole di esclusione).
- **"Cancella tutti i dati"** nelle impostazioni elimina database, foto dei follower e copia del modello.
- Testi e chat non compaiono mai nei log.

## 9. Fasi

| Fase | Cosa ottieni | Pronta quando |
|---|---|---|
| **1. Scheletro** | progetto Gradle, tema, tre sezioni, mascotte vettoriale, dati di esempio | l'app gira sul F3 con l'aspetto della web app, in tema chiaro e scuro |
| **2. Dati** | import dello zip, database, Analytics, Malmostose, chi ha smesso di seguirti | i test coincidono con il riferimento Python, e il tuo export vero si importa senza errori |
| **3. Rispondi** | condivisione da Instagram, schermata Rispondi, esempi e profilo del tuo stile | da Instagram arrivi alla schermata con il contatto e gli esempi pertinenti |
| **4. AI** | LiteRT-LM, generazione, valutatore con la verifica | sul F3 arrivano 3 proposte in tempi accettabili (obiettivo: meno di 30 secondi), con un punteggio verificato |
| **5. Rifinitura** | primo avvio, stati vuoti ed errori, accessibilità, prestazioni con export grandi | export da più di 100.000 messaggi importato senza blocchi |

Ogni fase finisce con una versione installabile (APK di debug) da provare sul telefono.

## 10. Rischi e domande aperte

- **Velocità sul F3**: non è verificata. Se la scheda grafica non è supportata bene, si passa al processore (più lento) o si riduce a 3 proposte.
- **Qualità in italiano di un modello da 1 miliardo di parametri**: potrebbe essere scarsa. L'alternativa è Gemma 4 E2B, migliore ma più pesante: da provare sul tuo telefono.
- **Versione minima di LiteRT-LM**: da verificare prima della fase 4.
- **Installazione su HyperOS**: serve il debug USB e "Installa via USB" con l'account Xiaomi attivo.
- **Java 25 e plugin Android**: si vede già alla prima compilazione, nella fase 1.
- **Export molto grandi**: la lettura a flusso e Room servono proprio a questo, ma vanno provati sul tuo export vero.
- **La web app**: resta come riferimento e prototipo. Decidi tu se tenerla aggiornata o congelarla.

## 11. Cosa serve da te

- **Fase 1**: debug USB attivo sul F3 e il telefono collegato al PC.
- **Fase 2**: l'export JSON di Instagram (basta la versione con follower e messaggi).
- **Fase 4**: scaricare il file del modello Gemma da Hugging Face, accettando la licenza. Ti indicherò il link esatto.

## 12. Stato al 26/12/2026

Tutte e cinque le fasi sono scritte, in `android/` (istruzioni in `android/LEGGIMI.md`).

**Verificato sul PC:**
- **16 test passano.** Sullo stesso export finto i numeri coincidono con la versione Python: follower, contatti, Malmostose e tutte le statistiche. Passano anche i test del motore delle risposte e dell'archivio. 4 test producono gli screenshot delle schermate, in tema chiaro e scuro, con le dimensioni del F3.
- L'APK di debug si compila (59 MB, solo arm64). Il lint non trova errori.

**Non ancora verificato:**
- **Sul telefono**: il F3 non era collegato.
- **Con il modello vero**: velocità, uso della scheda grafica del F3 e qualità delle risposte in italiano sono da provare.
- **Con il tuo export vero**: in particolare le prestazioni con export molto grandi.

**Differenze rispetto al piano:**
- **Database**: niente Room. L'export importato è salvato in un file binario compresso nella memoria privata dell'app, letto in memoria all'avvio. Il codice è più semplice e testabile sul PC, ed è adeguato fino a qualche centinaio di migliaia di messaggi.
- **Import**: gira nel ViewModel (coroutine), non in WorkManager. Se l'app viene chiusa durante l'import, va ripetuto.
- **Ricerca degli esempi**: solo BM25, cioè per parole in comune. Il secondo modello che confronta il significato dei testi non c'è: si aggiunge se gli esempi trovati non bastano.
- **Generazione**: una proposta alla volta, con il contatore "Proposta N di 4" e i secondi trascorsi. Il testo non compare mentre viene scritto.
- **LiteRT-LM** è alla versione 0.21.0 e richiede almeno Android 7, quindi sul F3 non ci sono problemi.
