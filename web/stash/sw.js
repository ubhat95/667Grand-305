// Retired: offline caching for all apps is now done by the one service worker at the
// start page (/sw.js). This removes the old Stash-only one from phones that had it.
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(
  caches.keys().then(ks => Promise.all(ks.filter(k => k.startsWith('stash-')).map(k => caches.delete(k))))
    .then(() => self.registration.unregister())));
