// Keeps the app screen available when your home computer can't be reached.
// Only the app itself is cached here; your item list is cached by the page (no photos).
// Paths are relative to this file, so the app works wherever it is hosted (now /stash/).
const CACHE = 'stash-v2';
const HOME = new URL('./', self.location).href;
const SHELL = ['./', 'manifest.json', 'icon.png'].map(p => new URL(p, self.location).href);
self.addEventListener('install', e => { e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL))); self.skipWaiting(); });
self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k.startsWith('stash-') && k !== CACHE).map(k => caches.delete(k)))));
  self.clients.claim();
});
self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== location.origin || !url.href.startsWith(HOME)) return;
  const rel = url.href.slice(HOME.length);
  if (rel.startsWith('api/') || rel.startsWith('photos/')) return;
  // Network first so updates show up; fall back to the saved copy when offline.
  e.respondWith(fetch(e.request).then(r => {
    if (r.ok) { const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); }
    return r;
  }).catch(() => caches.match(e.request).then(r => r || caches.match(HOME))));
});
