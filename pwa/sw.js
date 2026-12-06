const version = "blockwave-shell-v2.0.0";
const shell = [
  "/",
  "/index.html",
  "/app.css",
  "/app.js",
  "/view.js",
  "/crypto.js",
  "/operations.js",
  "/manifest.webmanifest",
  "/icon-192.png",
  "/icon-512.png",
];
self.addEventListener("install", (event) =>
  event.waitUntil(
    caches
      .open(version)
      .then((c) => c.addAll(shell))
      .then(() => self.skipWaiting()),
  ),
);
self.addEventListener("activate", (event) =>
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((k) => k.startsWith("blockwave-shell-") && k !== version)
            .map((k) => caches.delete(k)),
        ),
      )
      .then(() => self.clients.claim()),
  ),
);
self.addEventListener("fetch", (event) => {
  const { request } = event,
    url = new URL(request.url);
  if (
    request.method !== "GET" ||
    url.origin !== self.location.origin ||
    !shell.includes(url.pathname) ||
    url.search
  )
    return;
  event.respondWith(
    caches.open(version).then(async (cache) => (await cache.match(request)) || fetch(request)),
  );
});
