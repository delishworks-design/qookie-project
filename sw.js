const CACHE = 'kapetid-pos-v2026-12-09-1153';
const CORE = [
  './',
  './index.html',
  './menu.html',
  './barista.html',
  './payment.html',
  './owner.html',
  './version.json',
  './assets/coffee.svg',
  './assets/cookie.svg',
  './assets/hero-coffee.svg',
  './assets/hero-cookie.svg'
];

self.addEventListener('install', function (e) {
  e.waitUntil(
    caches.open(CACHE).then(function (cache) {
      return cache.addAll(CORE).catch(function () { return Promise.resolve(); });
    }).then(function () { return self.skipWaiting(); })
  );
});

self.addEventListener('activate', function (e) {
  e.waitUntil(
    caches.keys().then(function (keys) {
      return Promise.all(keys.filter(function (k) { return k !== CACHE; }).map(function (k) { return caches.delete(k); }));
    }).then(function () { return self.clients.claim(); })
  );
});

self.addEventListener('fetch', function (e) {
  var req = e.request;
  if (req.method !== 'GET') return;
  var url = new URL(req.url);
  if (url.origin !== location.origin) return;

  if (url.pathname.endsWith('/version.json') || url.pathname === '/version.json') {
    e.respondWith(fetch(req, { cache: 'no-store' }).catch(function () { return caches.match(req, { ignoreSearch: true }); }));
    return;
  }

  var isDoc = req.mode === 'navigate' || req.destination === 'document' || /\.html$/i.test(url.pathname) || url.pathname.endsWith('/');
  if (isDoc) {
    e.respondWith(
      fetch(req).then(function (res) {
        var copy = res.clone();
        caches.open(CACHE).then(function (cache) { cache.put(req, copy); });
        return res;
      }).catch(function () {
        return caches.match(req, { ignoreSearch: true }).then(function (cached) {
          return cached || caches.match('./index.html', { ignoreSearch: true });
        });
      })
    );
    return;
  }

  e.respondWith(
    caches.match(req, { ignoreSearch: true }).then(function (cached) {
      if (cached) return cached;
      return fetch(req).then(function (res) {
        if (res && (res.ok || res.type === 'opaque')) {
          var copy = res.clone();
          caches.open(CACHE).then(function (cache) { cache.put(req, copy); });
        }
        return res;
      }).catch(function () { return cached; });
    })
  );
});

self.addEventListener('notificationclick', function (e) {
  e.notification.close();
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (list) {
    for (var i = 0; i < list.length; i++) if (list[i].url.indexOf('menu.html') > -1) return list[i].focus();
    return list.length ? list[0].focus() : self.clients.openWindow('./menu.html');
  }));
});
