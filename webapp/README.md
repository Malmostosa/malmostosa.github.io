# Malmostosa per iPhone (webapp)

La stessa app Android, come PWA: si apre da Safari e si aggiunge alla schermata Home. Tutto gira nel browser:
lo zip dell'export si legge sul telefono, i dati stanno in IndexedDB e l'app non fa richieste in rete oltre ai propri file
(lo impone la Content-Security-Policy della build). Funziona offline dopo la prima apertura (service worker).

```bash
npm install
npm test          # il port del core Kotlin contro le fixture di android/app/src/test/resources
npm run build     # dist/ statico, con percorsi relativi: va bene sotto /Malmostosa/app/
npm run dev       # sviluppo
```

- `src/core/`: il port in TypeScript di `android/app/src/main/java/com/malmostosa/core/` (stessi numeri, verificati da `test/`).
- `src/ui/`: le schermate, con le stesse parole dell'app Android.
- Demo: senza import mostra `android/app/src/main/assets/demo_export.zip` (dati inventati).
- Font, logo e mascotte vengono da `web/fonts/` e `site/img/`, inclusi nella build.

Fuori da questa prima versione: lettura delle notifiche, condivisione verso l'app, OCR degli screenshot e la copia cifrata.
