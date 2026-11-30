// One service worker for the Home page and every app (scope "/"), so the single home
// screen icon keeps working when the computer can't be reached.
// Pages and files are fetched fresh when possible and saved as they load; the saved copy
// is used offline. App data (any /api/ path) and photos are never saved here.
const CACHE = 'home-v3';
const PRECACHE = ['/', '/manifest.json', '/css/home.css', '/js/home.js',
  '/images/icon.png', '/images/bg-waves.svg', '/images/bg-wide.webp'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => Promise.all(PRECACHE.map(u => c.add(u).catch(() => {})))));
  self.skipWaiting();
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))));
  self.clients.claim();
});

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== location.origin) return;
  if (/\/(api|photos)\//.test(url.pathname)) return;
  e.respondWith(fetch(e.request).then(r => {
    if (r.ok && r.type === 'basic') { const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); }
    return r;
  }).catch(async () => {
    const hit = await caches.match(e.request, { ignoreSearch: true });
    if (hit) return hit;
    if (e.request.mode === 'navigate') {
      const appRoot = url.pathname.match(/^\/[^/]+\//);
      return (appRoot && await caches.match(appRoot[0])) || caches.match('/');
    }
    return Response.error();
  }));
});
