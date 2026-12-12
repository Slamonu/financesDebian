const CACHE_VERSION = "my-wallet-pwa-v24";
const APP_SHELL_CACHE = `${CACHE_VERSION}:app-shell`;
const RUNTIME_CACHE = `${CACHE_VERSION}:runtime`;
const PAGE_CACHE = `${CACHE_VERSION}:pages`;
const API_CACHE = `${CACHE_VERSION}:api`;

// Pages are rendered in the app's language, so their offline copies are kept per language (#102).
const SUPPORTED_LANGUAGES = ["en", "pt"];
const DEFAULT_LANGUAGE = "en";
const LANGUAGE_COOKIE = "finance-language";
const LANGUAGE_STATE_KEY = "/__pwa/language";

const PAGE_URLS = [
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
    "/history"
];

const APP_SHELL_URLS = [
    "/offline.html",
    "/css/styles.css",
    "/js/theme.js",
    "/js/sidebar-menu.js",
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
    "/js/invoice-handover.js",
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
        Promise.all([
            caches.open(APP_SHELL_CACHE).then(cache => cache.addAll(APP_SHELL_URLS)),
            precachePages()
        ]).then(() => self.skipWaiting())
    );
});

self.addEventListener("activate", function (event) {
    const expectedCaches = new Set([APP_SHELL_CACHE, RUNTIME_CACHE, PAGE_CACHE, API_CACHE]);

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
    const url = new URL(request.url);

    try {
        const response = await fetch(request);
        if (response.ok && response.type === "basic") {
            await savePage(url.pathname, response.clone());
        }
        return response;
    } catch (error) {
        const language = requestedLanguage(url) || await chosenLanguage();
        const cache = await caches.open(PAGE_CACHE);
        return await cache.match(pageCacheKey(language, url.pathname))
            || await caches.match("/offline.html");
    }
}

/**
 * Saves an offline copy of every page in every language. The copies are fetched without cookies so that
 * asking for `?lang=` here does not change the language the user chose.
 */
async function precachePages() {
    const cache = await caches.open(PAGE_CACHE);
    await Promise.all(PAGE_URLS.flatMap(pathname => SUPPORTED_LANGUAGES.map(async language => {
        const response = await fetch(`${pathname}?lang=${language}`, {credentials: "omit"});
        if (!response.ok) {
            throw new Error(`Could not save ${pathname} (${language}) for offline use: ${response.status}`);
        }
        await cache.put(pageCacheKey(language, pathname), response);
    })));
}

/**
 * Keeps a page loaded from the server as the offline copy for its language. A page the user opened is
 * in the language they use, so that language is remembered for pages opened while offline.
 */
async function savePage(pathname, response) {
    const language = await pageLanguage(response.clone());
    if (!language) {
        return;
    }

    const cache = await caches.open(PAGE_CACHE);
    await cache.put(pageCacheKey(language, pathname), response);
    await cache.put(LANGUAGE_STATE_KEY, new Response(language, {headers: {"Content-Type": "text/plain"}}));
}

function pageCacheKey(language, pathname) {
    return `${self.location.origin}/__page-cache/${language}${pathname}`;
}

async function pageLanguage(response) {
    const header = supportedLanguage(response.headers.get("Content-Language"));
    if (header) {
        return header;
    }

    const html = await response.text();
    const match = html.match(/<html\b[^>]*\blang="([^"]+)"/i);
    return match ? supportedLanguage(match[1]) : null;
}

function requestedLanguage(url) {
    return supportedLanguage(url.searchParams.get("lang"));
}

/**
 * The language the user chose: the server's language cookie when the browser lets the service worker read
 * it, otherwise the language of the last page loaded from the server.
 */
async function chosenLanguage() {
    return await cookieLanguage() || await rememberedLanguage() || DEFAULT_LANGUAGE;
}

async function cookieLanguage() {
    if (!self.cookieStore) {
        return null;
    }

    try {
        const cookie = await self.cookieStore.get(LANGUAGE_COOKIE);
        return cookie ? supportedLanguage(cookie.value) : null;
    } catch (error) {
        return null;
    }
}

async function rememberedLanguage() {
    const cache = await caches.open(PAGE_CACHE);
    const saved = await cache.match(LANGUAGE_STATE_KEY);
    return saved ? supportedLanguage(await saved.text()) : null;
}

function supportedLanguage(value) {
    const language = String(value || "").trim().toLowerCase().split(/[-_,;]/)[0];
    return SUPPORTED_LANGUAGES.includes(language) ? language : null;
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

    return cachedResponse
        || await updateCache
        // Offline, another version of the file (styles.css?v=1.4.1 for ?v=1.4.2) or the app shell's unversioned
        // copy is better than none (#116).
        || await caches.match(request, {ignoreSearch: true})
        || new Response("", {status: 504, statusText: "Offline"});
}

async function fetchAndCache(request, cache) {
    const response = await fetch(request);
    if (isCacheableResponse(response)) {
        await cache.put(request, response.clone());
        await forgetOtherVersions(request, cache);
    }
    return response;
}

/** Pages link CSS and JS with the app version (?v=, #116): keep only the copy of the version just saved. */
async function forgetOtherVersions(request, cache) {
    const url = new URL(request.url);
    if (url.origin !== self.location.origin || !url.searchParams.has("v")) {
        return;
    }
    const copies = await cache.keys(request, {ignoreSearch: true});
    await Promise.all(copies
        .filter(copy => copy.url !== request.url)
        .map(copy => cache.delete(copy)));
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
