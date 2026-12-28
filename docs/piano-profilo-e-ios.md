# Piano: profilo (chi sei, chi analizzi) e app iOS

## Parte 1 — Profilo ragazzo/ragazza

### Cosa si imposta
Due scelte, al primo avvio (nuovo passo 0 dell'onboarding) e in Impostazioni:
- **Tu sei:** ragazzo / ragazza
- **Analizzi le chat con:** ragazzi / ragazze

Quattro combinazioni. Chi ha già l'app installata parte da "ragazzo che analizza ragazze" (come oggi), senza dover rifare l'onboarding.

### Cosa cambia in base al profilo
Le cinque tab restano le stesse, nello stesso ordine e con la stessa logica. Cambiano solo nomi, testi, colore e disegni.

| Cosa | Analizzi ragazze (oggi) | Analizzi ragazzi |
|---|---|---|
| Tab 2 | Ragazze | Ragazzi |
| Tab 3 | Falla innamorarla | Fallo innamorarlo |
| Tab 5 | Mentirose | Mentirosi |
| Giudizio su di lei/lui | Preciosa / Misteriosa / Malmostosa | Precioso / Misterioso / Malamente |
| Mascotte delle tab | la ragazza | il ricciolino (già disegnato) |

| Cosa | Tu sei ragazzo (oggi) | Tu sei ragazza |
|---|---|---|
| Sezione "il tuo giudizio" in Analytics | Malamente (precioso / misterioso / malamente), ricciolino | Malmostosa (preciosa / misteriosa / malmostosa), ragazza |
| Testi che parlano a te | "sei stato", "sei sicuro" | "sei stata", "sei sicura" |

### Come lo costruiamo
1. **Modello** — `core/Profile.kt`: `Profile(me: Sex, them: Sex)`, salvato con le altre preferenze in `Store.kt`. Default `me = M, them = F`.
2. **Filtro chat** — `AppViewModel.counted()` oggi tiene le chat dove `Gender.guess == "f"`: diventa `== profile.them`. `Gender.kt` riconosce già entrambi i sessi, non cambia.
3. **Testi** — un solo file `ui/Words.kt` con le parole che cambiano (`w.girls`, `w.her`, `w.label(verdict)`, `w.youWere`…), letto da tutte le schermate. Oggi ci sono circa 140 stringhe con un genere fissato da passare in rassegna (Ragazze, Rispondi, Falla innamorarla, Analytics, Mentirose, onboarding, prompt Gemini).
4. **Giudizi** — `Verdicts.kt` ha già le etichette maschili (le usa Malamente): la scelta dell'etichetta passa per il profilo invece di essere fissa.
5. **Red flag** — le parole dipendono dalla combinazione:
   - lui verso di te ragazza: *sorella, sis, sore, amica mia* (da decidere insieme), "sono fidanzato", "la mia ragazza"
   - stesso sesso: "bro/fra/zio" tra ragazzi è normale, quindi quella categoria si spegne; restano fidanzato/a e distanza.
   Non abbiamo chat reali di questi casi per tararle: partono come elenco ragionato e si mostrano solo come avviso, come oggi.
6. **Prompt Gemini** — `GeminiPrompt.kt` scrive "lei/lui", "ragazza/ragazzo" e il tono in base al profilo.
7. **Colore** — tre palette (fucsia di default, cobalto, rosso), scelte nelle impostazioni, indipendenti dal profilo.
8. **Mascotte** — il ricciolino oggi ha solo la faccia "malamente". Servono le altre quattro espressioni sul suo stesso corpo (imbronciato, pensieroso, sorriso, precioso), con lo stesso procedimento di `tools/build_mascot.py`. `Mascot(mood)` sceglie ragazza o ragazzo in base al profilo.
9. **Test** — screenshot Roborazzi delle quattro combinazioni; test che il filtro chat segua `them`; test delle red flag per combinazione.

Ordine di lavoro: 1–2–4 (logica, piccolo) → 3–6 (testi, il pezzo più lungo) → 8 (disegni) → 5 → 7 → 9, poi installazione sul telefono.

### Decisioni prese (28/12/2026)
- Il ragazzo giudicato si chiama **Malamente** (precioso / misterioso / malamente), sia nelle tab sia nella sezione su di te: c'è una sola parola per il maschile.
- La sezione che giudica come ti comporti tu: se sei una ragazza ti dà della **Malmostosa**.
- Le due UI sono quella per chi è ragazzo e quella per chi è ragazza: il colore non dipende dal profilo; nomi delle tab e mascotte seguono chi analizzi, la sezione su di te segue chi sei.
- App iPhone: in sospeso.
- Il marchio resta "Malmostosa" per tutti.
- Colore: il **fucsia** resta il default per tutti, come il marchio. Nelle impostazioni si può passare a **cobalto** (`#2B50E6`) o **rosso** (`#D42A2A`), per chiunque.

### Decisioni aperte
- **Parole red flag** per una ragazza che analizza ragazzi: da scegliere insieme.

---

## Parte 2 — App per iPhone (in sospeso)

### Com'è fatta oggi l'app
- Kotlin + Jetpack Compose, solo Android.
- La logica (`core/`, ~2.300 righe: import export, giudizi, fasi, red flag, statistiche) è Kotlin quasi puro; usa `java.io`, `java.util.zip` e `java.text.Normalizer`, che su iOS non ci sono e vanno sostituiti.
- Parti solo Android: OCR degli screenshot (ML Kit), apertura dell'app Gemini (`com.google.android.apps.bard`), ricezione degli screenshot condivisi da Instagram, selettore file, salvataggio su disco.

### Strada consigliata: Kotlin Multiplatform + Compose Multiplatform
Compose per iOS è stabile da Compose Multiplatform 1.8.0 (maggio 2025). Si tengono lo stesso codice Kotlin e le stesse schermate Compose; si riscrive solo ciò che tocca il sistema.
1. Spostare `core/` in un modulo condiviso; sostituire zip/file con una libreria multipiattaforma (es. okio) e `Normalizer` con una versione per piattaforma.
2. Spostare `ui/` in Compose Multiplatform (font e mascotte vanno nelle risorse condivise; il tema c'è già).
3. Parti iOS: OCR con il Vision di Apple, selettore file iOS, invio a Gemini tramite foglio di condivisione, e una *share extension* (piccolo pezzo Swift) per ricevere gli screenshot da Instagram.
Riscrivere tutto in SwiftUI vorrebbe dire mantenere due app: sconsigliato.

### Il problema vero: serve un Mac
Il codice iOS si compila e si firma solo su macOS con Xcode. Da Fedora non si può. Opzioni:
- un Mac (anche un Mac mini usato) — la più comoda per provare e correggere;
- un Mac in affitto nel cloud;
- compilare con servizi CI su macOS (GitHub Actions, Codemagic) senza avere un Mac: funziona, ma ogni prova passa da un build remoto ed è lento.
Serve anche un iPhone per provarla.

### Come consegnarla
- **TestFlight, tester interni** (consigliato per uso personale): fino a 100 tester del proprio account, nessuna revisione Apple per i build interni, ogni build vale 90 giorni e poi va ricaricato. Richiede l'Apple Developer Program (circa 99 € l'anno, da confermare).
- **App Store**: revisione Apple. Rischi da considerare: il riferimento a Instagram nel nome o nella descrizione (non deve sembrare un'app ufficiale) e i testi tipo "Mentirose"/"Malmostosa", che un revisore potrebbe leggere come offensivi.
- **Account Apple gratuito**: installa solo sul proprio iPhone da Xcode e scade dopo 7 giorni. Utile solo per provare.

### Prima di partire
- Va chiusa prima la Parte 1, così il passaggio a Kotlin Multiplatform si fa una volta sola sul codice definitivo.
- Questa scelta cambia la regola "si consegna solo l'app Android": va confermata.
- Prima delle due app vanno comunque tolti gli strumenti di debug (`OcrDumpActivity`, `ImportProbeActivity`, `llm/Llm.kt`).
