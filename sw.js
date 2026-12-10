const CACHE='velox-glass-v1';
const files=['./','./index.html','./ui/dashboard.css','./ui/dashboard.js','./ui/trip.js','./ui/segment.wasm','./ui/contours.svg','./manifest.json','./launchericon-192x192.png','./launchericon-512x512.png'];
const local=new Set(files.map(path=>new URL(path,self.registration.scope).href));
self.addEventListener('install',event=>event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(files)).then(()=>self.skipWaiting())));
self.addEventListener('activate',event=>event.waitUntil(caches.keys().then(names=>Promise.all(names.filter(name=>name!==CACHE && (name==='velox-v2'||name.startsWith('velox-glass-'))).map(name=>caches.delete(name)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',event=>{
  if(event.request.method!=='GET'||!local.has(event.request.url))return;
  event.respondWith(caches.open(CACHE).then(async cache=>(await cache.match(event.request))||fetch(event.request)));
});
