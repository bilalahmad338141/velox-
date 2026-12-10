const CACHE = 'velox-glass-v4';
const files = ['./', './index.html', './ui/dashboard.css', './ui/dashboard.js', './ui/trip.js',
  './ui/segment.wasm', './ui/contours.svg', './ui/lens.svg', './manifest.json', './launchericon-192x192.png', './launchericon-512x512.png'];
const local = new Set(files.map(path => new URL(path, self.registration.scope).href));
self.addEventListener('install', event => event.waitUntil(
  caches.open(CACHE).then(cache => cache.addAll(files)).then(() => self.skipWaiting())
));
self.addEventListener('activate', event => event.waitUntil(
  caches.keys().then(names => Promise.all(names.filter(name => name !== CACHE &&
    (name === 'velox-v2' || name.startsWith('velox-glass-'))).map(name => caches.delete(name))))
    .then(() => self.clients.claim())
));
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  url.hash = '';
  url.search = '';
  if (!local.has(url.href)) return;
  const key = event.request.mode === 'navigate' ? new URL('./index.html', self.registration.scope).href : url.href;
  event.respondWith(caches.open(CACHE).then(async cache => (await cache.match(key)) || fetch(event.request)));
});
