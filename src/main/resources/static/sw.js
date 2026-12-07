const CACHE_VERSION = "my-wallet-pwa-v20";
const APP_SHELL_CACHE = `${CACHE_VERSION}:app-shell`;
const RUNTIME_CACHE = `${CACHE_VERSION}:runtime`;
const API_CACHE = `${CACHE_VERSION}:api`;

const APP_SHELL_URLS = [
    "/offline.html",
    "/login",
    "/dashboard",
    "/expenses",
    "/incomes",
    "/categories",
    "/products",
    "/vendors",
    "/invoice-products",
    "/ai/invoice-reader",
    "/account",
    "/history",
    "/css/styles.css",
    "/js/auth-guard.js",
    "/js/auth-page.js",
    "/js/finance-records.js",
    "/js/people.js",
    "/js/account.js",
    "/js/history.js",
    "/js/categories.js",
    "/js/category-picker.js",
    "/js/new-row.js",
    "/js/products.js",
    "/js/vendors.js",
    "/js/invoice-products.js",
    "/js/ai-invoice-reader.js",
    "/js/chart/chart-white.js",
    "/js/chart/chart-utils.js",
    "/js/chart/finance-charts.js",
    "/manifest.json",
    "/icons/icon-192.png",
    "/icons/icon-512.png",
    "/icons/maskable-icon-192.png",
    "/icons/maskable-icon-512.png"
];

const SAME_ORIGIN_STATIC_PREFIXES = [
    "/css/",
    "/js/",
    "/icons/"
];

self.addEventListener("install", function (event) {
    event.waitUntil(
        caches.open(APP_SHELL_CACHE)
            .then(cache => cache.addAll(APP_SHELL_URLS))
            .then(() => self.skipWaiting())
    );
});

self.addEventListener("activate", function (event) {
    const expectedCaches = new Set([APP_SHELL_CACHE, RUNTIME_CACHE, API_CACHE]);

    event.waitUntil(
        caches.keys()
            .then(cacheNames => Promise.all(
                cacheNames
                    .filter(cacheName => cacheName.startsWith("my-wallet-pwa-") && !expectedCaches.has(cacheName))
                    .map(cacheName => caches.delete(cacheName))
            ))
            .then(() => self.clients.claim())
    );
});

self.addEventListener("fetch", function (event) {
    const {request} = event;

    if (request.method !== "GET" || (request.cache === "only-if-cached" && request.mode !== "same-origin")) {
        return;
    }

    const url = new URL(request.url);

    if (url.origin === self.location.origin && url.pathname.startsWith("/api/")) {
        event.respondWith(networkFirstApi(request));
        return;
    }

    if (request.mode === "navigate") {
        event.respondWith(networkFirstPage(request));
        return;
    }

    if (isCacheableStaticRequest(url)) {
        event.respondWith(staleWhileRevalidate(request));
    }
});

self.addEventListener("message", function (event) {
    if (event.data && event.data.type === "CLEAR_API_CACHE") {
        event.waitUntil(caches.delete(API_CACHE));
    }
});

async function networkFirstPage(request) {
    try {
        const response = await fetch(request);
        if (response.ok && response.type === "basic") {
            const cache = await caches.open(RUNTIME_CACHE);
            await cache.put(request, response.clone());
        }
        return response;
    } catch (error) {
        const cache = await caches.open(RUNTIME_CACHE);
        const url = new URL(request.url);
        return await cache.match(request)
            || await cache.match(url.pathname)
            || await caches.match("/offline.html");
    }
}

async function networkFirstApi(request) {
    const cacheKey = await apiCacheKey(request);

    try {
        const response = await fetch(request);
        if (response.ok) {
            const cache = await caches.open(API_CACHE);
            await cache.put(cacheKey, response.clone());
        }
        return response;
    } catch (error) {
        const cachedResponse = await caches.match(cacheKey);
        if (cachedResponse) {
            return withOfflineHeader(cachedResponse);
        }

        return new Response(
            JSON.stringify({message: "Offline and no cached data is available yet."}),
            {
                status: 503,
                headers: {
                    "Content-Type": "application/json",
                    "Cache-Control": "no-store"
                }
            }
        );
    }
}

async function staleWhileRevalidate(request) {
    const cache = await caches.open(RUNTIME_CACHE);
    const cachedResponse = await cache.match(request);
    const updateCache = fetchAndCache(request, cache).catch(() => undefined);

    return cachedResponse || await updateCache || new Response("", {status: 504, statusText: "Offline"});
}

async function fetchAndCache(request, cache) {
    const response = await fetch(request);
    if (isCacheableResponse(response)) {
        await cache.put(request, response.clone());
    }
    return response;
}

function isCacheableStaticRequest(url) {
    if (url.origin !== self.location.origin) {
        return url.hostname === "cdn.jsdelivr.net";
    }

    return SAME_ORIGIN_STATIC_PREFIXES.some(prefix => url.pathname.startsWith(prefix))
        || url.pathname === "/manifest.json"
        || url.pathname === "/offline.html";
}

function isCacheableResponse(response) {
    return response.ok || response.type === "opaque";
}

async function apiCacheKey(request) {
    const url = new URL(request.url);
    const authorization = request.headers.get("Authorization") || "anonymous";
    const userScope = await stableDigest(authorization);
    return new Request(`${self.location.origin}/__api-cache/${userScope}${url.pathname}${url.search}`);
}

async function stableDigest(value) {
    if (self.crypto && self.crypto.subtle) {
        const encodedValue = new TextEncoder().encode(value);
        const digest = await self.crypto.subtle.digest("SHA-256", encodedValue);
        return Array.from(new Uint8Array(digest))
            .map(byte => byte.toString(16).padStart(2, "0"))
            .join("")
            .slice(0, 32);
    }

    let hash = 5381;
    for (let index = 0; index < value.length; index += 1) {
        hash = ((hash << 5) + hash) + value.charCodeAt(index);
        hash |= 0;
    }
    return Math.abs(hash).toString(36);
}

function withOfflineHeader(response) {
    const headers = new Headers(response.headers);
    headers.set("X-My-Wallet-Offline", "true");
    return new Response(response.body, {
        status: response.status,
        statusText: response.statusText,
        headers
    });
}
