/**
 * 行吟博客 PWA Service Worker（仅生产环境注册）。
 *
 * 策略（对应 docs/mobile-development-plan.md M1 / M5）：
 * - 导航请求：网络优先，失败时回退到缓存的 app shell（离线仍能看到上次的页面壳）
 * - /assets/ 带 hash 的静态资源：缓存优先（内容不变，可长期缓存）
 * - 图片/图标/manifest：后台更新（stale-while-revalidate）
 * - /api/：完全不拦截，始终走网络，避免缓存登录态/隐私数据
 * - 非 GET、跨域请求：不拦截
 *
 * 发布新版本时如需强制清空旧缓存，把 CACHE_VERSION 递增即可。
 */
const CACHE_VERSION = 'v1'
const CACHE_NAME = `xingyin-shell-${CACHE_VERSION}`
const APP_SHELL = [
  '/',
  '/index.html',
  '/manifest.webmanifest',
  '/favicon.svg',
  '/favicon.ico',
  '/icons/icon-192.png',
  '/icons/icon-512.png',
]

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(CACHE_NAME)
      .then((cache) => cache.addAll(APP_SHELL))
      .then(() => self.skipWaiting()),
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((key) => key.startsWith('xingyin-shell-') && key !== CACHE_NAME)
            .map((key) => caches.delete(key)),
        ),
      )
      .then(() => self.clients.claim()),
  )
})

function isCacheableStatic(url) {
  return (
    url.pathname.startsWith('/assets/') ||
    url.pathname.startsWith('/icons/') ||
    /\.(?:css|js|mjs|woff2?|png|jpe?g|webp|avif|svg|ico|gif)$/i.test(url.pathname)
  )
}

async function networkFirstNavigation(request) {
  const cache = await caches.open(CACHE_NAME)
  try {
    const response = await fetch(request)
    if (response && response.ok) {
      cache.put('/index.html', response.clone()).catch(() => undefined)
    }
    return response
  } catch (error) {
    const cached = (await cache.match('/index.html')) || (await cache.match('/'))
    if (cached) return cached
    throw error
  }
}

async function cacheFirst(request) {
  const cache = await caches.open(CACHE_NAME)
  const cached = await cache.match(request)
  if (cached) return cached
  const response = await fetch(request)
  if (response && response.ok) {
    cache.put(request, response.clone()).catch(() => undefined)
  }
  return response
}

async function staleWhileRevalidate(request) {
  const cache = await caches.open(CACHE_NAME)
  const cached = await cache.match(request)
  const update = fetch(request)
    .then((response) => {
      if (response && response.ok) {
        cache.put(request, response.clone()).catch(() => undefined)
      }
      return response
    })
    .catch(() => undefined)
  if (cached) {
    // 后台刷新，不阻塞返回
    update.catch(() => undefined)
    return cached
  }
  const fresh = await update
  if (fresh) return fresh
  return new Response('', { status: 504, statusText: 'Offline' })
}

self.addEventListener('fetch', (event) => {
  const { request } = event
  if (request.method !== 'GET') return

  const url = new URL(request.url)
  if (url.origin !== self.location.origin) return
  // 接口与鉴权相关请求永远走网络
  if (url.pathname.startsWith('/api/')) return

  if (request.mode === 'navigate') {
    event.respondWith(networkFirstNavigation(request))
    return
  }

  if (url.pathname.startsWith('/assets/')) {
    event.respondWith(cacheFirst(request))
    return
  }

  if (isCacheableStatic(url)) {
    event.respondWith(staleWhileRevalidate(request))
  }
})
