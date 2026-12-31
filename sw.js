const CACHE_NAME = 'openmycaltracker-b01f0caafb';
// The service worker can be served from a subpath (GitHub Pages project sites), so every
// absolute path is derived from its own scope rather than assumed to be at the site root.
const BASE = new URL(self.registration.scope).pathname;
const PRECACHE_URLS = ["/CALTRACKER/","/CALTRACKER/apple-touch-icon.png","/CALTRACKER/assets/index-C0K7nUkp.js","/CALTRACKER/assets/index-CnTGdDFn.css","/CALTRACKER/BingSiteAuth.xml","/CALTRACKER/google645a3c5ef2413ec8.html","/CALTRACKER/icon-192.png","/CALTRACKER/icon-512.png","/CALTRACKER/icon.svg","/CALTRACKER/index.html","/CALTRACKER/manifest.webmanifest","/CALTRACKER/robots.txt"];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(CACHE_NAME)
      .then((cache) => cache.addAll(PRECACHE_URLS))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;

  // Network-first for HTML/navigation so new deployments appear on reload.
  const isNav =
    event.request.mode === 'navigate' ||
    url.pathname === BASE ||
    url.pathname === BASE + 'index.html';

  if (isNav) {
    event.respondWith(
      fetch(event.request)
        .then((res) => {
          if (res.ok && res.type === 'basic') {
            const clone = res.clone();
            event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.put(event.request, clone)));
          }
          return res;
        })
        .catch(() =>
          caches
            .match(event.request, { ignoreVary: true })
            .then((c) => c || caches.match('/index.html', { ignoreVary: true }) || caches.match('/', { ignoreVary: true }))
        )
    );
    return;
  }

  event.respondWith(
    caches.match(event.request, { ignoreVary: true }).then((cached) => {
      if (cached) return cached;
      return fetch(event.request).then((res) => {
        if (res.ok && res.type === 'basic') {
          const clone = res.clone();
          event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.put(event.request, clone)));
        }
        return res;
      });
    })
  );
});
