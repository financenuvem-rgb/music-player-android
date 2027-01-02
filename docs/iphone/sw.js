// Guarda o app para abrir sem internet. Mude VERSION a cada publicação.
const VERSION = 'web-0.1.0';
const FILES = ['./', 'app.css', 'app.js', 'db.js', 'icons.js', 'player.js', 'tags.js', 'manifest.webmanifest',
  'fonts/archivo-regular.woff2', 'fonts/archivo-medium.woff2', 'fonts/archivo-semibold.woff2', 'fonts/archivo-display.woff2',
  'img/icon-180.png', 'img/icon-192.png', 'img/icon-512.png'];
addEventListener('install', e => e.waitUntil(caches.open(VERSION).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'reload' }))))));
addEventListener('activate', e => e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k.startsWith('web-') && k !== VERSION).map(k => caches.delete(k))))));
addEventListener('fetch', e => {
  if (e.request.method !== 'GET' || !e.request.url.startsWith(registration.scope)) return;
  e.respondWith(caches.open(VERSION).then(c => c.match(e.request, { ignoreSearch: true })).then(r => r || fetch(e.request)));
});
