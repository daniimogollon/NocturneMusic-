/* Nocturne Music Service Worker v2.19 */
const CACHE = 'nocturne-v2.21';
const PRECACHE = [
  './',
  './index.html',
  './manifest.webmanifest',
  './icon-192.png',
  './icon-512.png',
  './apple-touch-icon.png',
  'https://cdnjs.cloudflare.com/ajax/libs/jsmediatags/3.9.5/jsmediatags.min.js'
];

self.addEventListener('install', (event) => {
  self.skipWaiting();
  event.waitUntil(
    caches.open(CACHE).then((cache) =>
      Promise.all(
        PRECACHE.map((url) =>
          cache.add(url).catch((err) => console.warn('precache fail', url, err))
        )
      )
    )
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k)))
    ).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;

  const url = new URL(req.url);

  // APIs externas (letras etc.): red normal, sin cache forzado
  if (url.origin !== self.location.origin && !url.href.includes('jsmediatags')) {
    return;
  }

  // Navegación / HTML → red primero, offline = index cacheado
  if (req.mode === 'navigate' || (req.headers.get('accept') || '').includes('text/html')) {
    event.respondWith(
      fetch(req)
        .then((res) => {
          const copy = res.clone();
          caches.open(CACHE).then((c) => {
            c.put('./index.html', copy);
            c.put(req, res.clone()).catch(() => {});
          }).catch(() => {});
          return res;
        })
        .catch(() =>
          caches.match('./index.html')
            .then((r) => r || caches.match('/index.html') || caches.match('./'))
        )
    );
    return;
  }

  // Estáticos: cache primero
  event.respondWith(
    caches.match(req).then((cached) => {
      if (cached) {
        // actualizar en segundo plano
        fetch(req).then((res) => {
          if (res && res.ok && url.origin === self.location.origin) {
            caches.open(CACHE).then((c) => c.put(req, res)).catch(() => {});
          }
        }).catch(() => {});
        return cached;
      }
      return fetch(req).then((res) => {
        if (res && res.ok && (url.origin === self.location.origin || url.href.includes('jsmediatags'))) {
          const copy = res.clone();
          caches.open(CACHE).then((c) => c.put(req, copy)).catch(() => {});
        }
        return res;
      });
    })
  );
});
