// Offline: every file of the app is cached at install. Nothing else is fetched: the app makes no other requests.
const VERSION = '__VERSION__';
const FILES = __FILES__;
const CACHE = 'malmostosa-' + VERSION;

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(FILES.map((f) => new URL(f, self.registration.scope).href))).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((k) => k.startsWith('malmostosa-') && k !== CACHE).map((k) => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET' || new URL(req.url).origin !== self.location.origin) return;
  e.respondWith(
    caches.open(CACHE).then(async (c) => {
      // the page: from the server when there is one (a new version shows at once), else from the cache
      if (req.mode === 'navigate') {
        try { return await fetch(req); } catch { return (await c.match(new URL('./', self.registration.scope).href)) ?? Response.error(); }
      }
      // the rest has hashed names: the cached copy is the right one
      return (await c.match(req, { ignoreSearch: true })) ?? fetch(req);
    }),
  );
});
