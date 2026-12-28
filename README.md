<p align="center">
  <img src="docs/img/mascotte-lei.png" alt="La mascotte di Malmostosa: malmostosa, preciosa e malamente" width="520">
</p>

<h1 align="center">Malmostosa</h1>

<p align="center">
  Le tue chat di Instagram, lette sul tuo telefono.<br>
  Chi ti risponde, chi ti cerca, chi ti lascia sul visualizzato. E cosa scriverle adesso.
</p>

<p align="center">
  <b>I tuoi messaggi non escono dal telefono.</b> L'app non ha nemmeno il permesso di usare internet.
</p>

<p align="center">
  <a href="https://davide-santaniello-eng.github.io/Malmostosa/"><b>Sito</b></a> ·
  <a href="https://davide-santaniello-eng.github.io/Malmostosa/app/"><b>Webapp per iPhone</b></a> ·
  <a href="https://github.com/davide-santaniello-eng/Malmostosa/releases/latest"><b>Scarica l'APK per Android</b></a>
</p>

<p align="center">
  <img src="docs/img/hero.png" alt="Quattro schermate dell'app: Rispondi, Malmostometro, Falla innamorarla, Analytics" width="100%">
</p>

---

## Perché esiste

Instagram doveva servire a postare tramonti. Poi è diventato l'app di dating più usata d'Italia, solo che nessuno ha avvisato le regole. Niente match, niente "non mi interessa": un cuoricino a una storia alle due di notte, un "ahah" dopo tre giorni, e un visualizzato che pesa come una sentenza.

Malmostosa prende le tue chat e fa quello che nessuno ha il coraggio di fare: conta. Chi ti risponde in quattro minuti e chi in quattro giorni. Chi ti cerca solo quando si annoia. Chi ti segue ancora, ma "solo per vedere".

Poi, sorpresa, gira lo specchio. Il ghosting non lo fanno solo gli altri. In **"Sei un Malamente?"** (per le ragazze **"Sei una Malmostosa?"**) l'app misura anche te, con lo stesso metro e senza sconti: monosillabi, chat lasciate a metà, gente smessa di seguire alla chetichella.

Non è un manuale per manipolare la gente. I dati dicono che le chat andate bene avevano un solo trucco: rispondere, fare domande, farsi vivi. Rivoluzionario, lo sappiamo. E se l'app ti becca a fare il malamente, la cura è una: scrivi come vorresti che scrivessero a te.

## Cosa fa

Scarichi da Instagram l'export delle tue informazioni, lo apri in Malmostosa e l'app conta tutto lì, sul telefono.

| | |
|---|---|
| **Rispondi** | Incolli il messaggio che ti è arrivato, o alleghi lo screenshot della chat, e scegli il contatto. L'app ti mostra come sta andando e prepara un testo per Gemini, senza nomi né username, per avere tre risposte nel tuo stile. Il testo lo vedi prima e lo mandi tu. |
| **Malmostometro** | Ogni chat ha un verdetto: *malmostosa*, *preciosa* o *misteriosa*, con i motivi. Quanto ti risponde, dopo quanto, chi scrive per primo. |
| **Falla innamorarla** | Una dashboard a fasi: si parte da chi ricontattare (fase 0), poi l'aggancio, la prima chiacchierata, l'uscita. Ogni fase chiusa mostra i suoi numeri, aperta le tue frasi che hanno funzionato davvero. |
| **Analytics** | Messaggi al mese, quando scrivi, tempi di risposta, chi ti cerca, chat lasciate in sospeso, red flag, e le chat da collegare al loro profilo Instagram. |
| **Mentirose** | Gli account che segui e che non ti seguono, dai più recenti. |

<p align="center">
  <img src="docs/img/dark_3d_malamente.png" alt="Sezione Malamente" width="24%">
  <img src="docs/img/dark_8b_da_ricontattare.png" alt="Falla innamorarla con la fase 0 aperta" width="24%">
  <img src="docs/img/dark_2_risposte.png" alt="Rispondi con il messaggio incollato" width="24%">
  <img src="docs/img/dark_5_impostazioni.png" alt="Impostazioni" width="24%">
</p>

## Per ragazzi e per ragazze

Al primo avvio scegli chi sei e con chi parli: ragazzo o ragazza, ragazze o ragazzi. Le schede restano le stesse, cambiano nomi, mascotte e red flag.

<p align="center">
  <img src="docs/img/mascotte-lui.png" alt="La mascotte maschile: misterioso, precioso, malamente" width="420">
</p>

Il colore lo scegli nelle impostazioni: fucsia, cobalto o rosso, su sfondo scuro o chiaro.

<p align="center">
  <img src="docs/img/colori.png" alt="Analytics con tema chiaro fucsia, scuro cobalto e chiaro rosso" width="80%">
</p>

## I tuoi dati restano tuoi

- **Niente internet.** L'APK non dichiara il permesso `INTERNET`. Lo puoi controllare tu con `aapt2 dump permissions app-debug.apk`: Android non lascia uscire nulla da un'app che non lo ha.
- **Niente account, niente server, niente analytics.** Non c'è un backend. L'export di Instagram viene letto e salvato nella memoria privata dell'app.
- **Gemini solo se lo chiedi tu.** Quando premi "Chiedi a Gemini" vedi prima il testo esatto, senza nomi né username, e si apre l'app Gemini. Decidi tu se inviarlo. È l'unico momento in cui qualcosa può uscire dal telefono, e passa da un'altra app.
- **Notifiche di Instagram, se le attivi.** L'app legge solo quelle di Instagram, per mostrarti chi ti ha appena scritto. Restano sul telefono 14 giorni.
- **Backup off.** I dati non finiscono nei backup automatici di Google. Il backup lo fai tu, su un file, quando vuoi.
- **"Cancella tutti i dati"** nelle impostazioni toglie davvero tutto.

Il codice è aperto proprio per questo: non devi fidarti, puoi controllare.

## Installarla

**Android.** Scarica l'APK dall'ultima [Release](https://github.com/davide-santaniello-eng/Malmostosa/releases/latest) e aprilo sul telefono. Android ti chiederà di permettere l'installazione da quella app, per esempio dal browser o da File. Serve Android 13 o più recente, su un processore a 64 bit (arm64).

Per controllare che l'APK sia quello originale, l'impronta SHA-256 del certificato di firma è:

```
04:57:BC:9C:44:0B:84:63:9B:FA:DF:A7:10:DB:2A:D5:B7:67:65:EB:9E:81:56:FB:21:54:C2:AD:F3:DC:54:F7
```

Puoi anche compilarla tu dal codice:

```bash
cd android
./gradlew :app:installDebug
```

I dettagli (telefono in modalità sviluppatore, import dell'export, export successivi) sono in [android/LEGGIMI.md](android/LEGGIMI.md).

**Sito:** https://davide-santaniello-eng.github.io/Malmostosa/

**iPhone.** Apri https://davide-santaniello-eng.github.io/Malmostosa/app/ in Safari e tocca Condividi › Aggiungi alla schermata Home. Funziona anche senza rete, e i dati restano nel telefono: la webapp non manda niente a nessun server.

### L'export di Instagram

Instagram › Impostazioni › Centro gestione account › Le tue informazioni › **Scarica le tue informazioni**, formato **JSON**. Quando arriva, lo scegli nell'app.

Senza export l'app mostra dati di esempio inventati. Sono quelli che vedi negli screenshot.

## Sviluppo

| Cartella | Cosa c'è |
|---|---|
| `android/` | l'app, in Kotlin e Jetpack Compose. La logica è in `core/`, in Kotlin puro, testata sul PC |
| `tools/` | generatori della mascotte, dell'export di esempio e dei dati di test |
| `*.py`, `web/` | il primo prototipo, in Python, e la versione di riferimento dei calcoli |

```bash
cd android
./gradlew :app:testDebugUnitTest                                            # test
./gradlew testDebugUnitTest -Proborazzi.test.record=true                   # screenshot in app/build/screenshots/
```

## Licenza e marchio

Il codice è software libero sotto **[GNU AGPL-3.0](LICENSE)**: puoi usarlo, studiarlo, modificarlo e ridistribuirlo. Se pubblichi una versione modificata, anche solo come sito, devi pubblicarne il codice con la stessa licenza.

Il **nome Malmostosa, il logo e la mascotte non fanno parte della licenza**: tutti i diritti sono riservati. Un fork deve avere nome e grafica sue. Le regole sono in [MARCHIO.md](MARCHIO.md).

Malmostosa non è affiliata, approvata o sponsorizzata da Instagram o da Meta.
