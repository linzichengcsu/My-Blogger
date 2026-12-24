/**
 * 移动端外壳（< 768px）：
 * - 顶部简洁栏：首页品牌 + 搜索入口；深层页面返回按钮 + 页面标题
 * - 底部 Tab：首页 / 搜索 / 写文章 / 通知 / 我的
 * - 安全区、离线提示、通知未读轮询
 *
 * 业务页面与桌面端共用同一套路由，只有外壳按断点切换。
 */
import { Suspense, useEffect, useMemo, useRef } from 'react'
import { Badge, Skeleton } from 'antd'
import {
  BellOutlined,
  BookOutlined,
  EditOutlined,
  HomeOutlined,
  LeftOutlined,
  SearchOutlined,
  UserOutlined,
} from '@ant-design/icons'
import { Link, Outlet, useLocation, useNavigate, useNavigationType } from 'react-router-dom'
import { ROUTES } from '@/constants/routes'
import { useNotificationStore, useAuthStore } from '@/stores'
import { useNotificationPolling } from '@/hooks/useNotificationPolling'
import { useOnlineStatus } from '@/hooks/useOnlineStatus'
import ReadingProgress from '@/components/mobile/ReadingProgress'

const TAB_ROOT_PATHS = new Set<string>([ROUTES.home, ROUTES.search, ROUTES.notifications, ROUTES.profile])

function shouldHideTabbar(pathname: string): boolean {
  return (
    pathname.startsWith('/articles/') ||
    pathname === ROUTES.write ||
    pathname.startsWith('/edit/') ||
    pathname.startsWith('/messages') ||
    pathname === ROUTES.login ||
    pathname === ROUTES.register ||
    pathname === ROUTES.forgotPassword ||
    pathname.startsWith('/admin')
  )
}

function showActionBar(pathname: string): boolean {
  return pathname.startsWith('/articles/') || pathname === ROUTES.write || pathname.startsWith('/edit/')
}

function resolveTitle(pathname: string): string {
  if (pathname === ROUTES.home) return '行吟博客'
  if (pathname.startsWith('/search')) return '搜索'
  if (pathname === ROUTES.notifications) return '通知'
  if (pathname === ROUTES.profile) return '我的'
  if (pathname.startsWith('/u/')) return '用户主页'
  if (pathname.startsWith('/articles/')) return '文章'
  if (pathname === ROUTES.write || pathname.startsWith('/edit/')) return '写文章'
  if (pathname.startsWith('/messages')) return '私信'
  if (pathname === ROUTES.login) return '登录'
  if (pathname === ROUTES.register) return '注册'
  if (pathname === ROUTES.forgotPassword) return '找回密码'
  if (pathname.startsWith('/admin')) return '管理后台'
  return '行吟博客'
}

function MobileHeader({
  pathname,
  onBack,
  onSearch,
}: {
  pathname: string
  onBack: () => void
  onSearch: () => void
}) {
  const isHome = pathname === ROUTES.home
  const showBack = !TAB_ROOT_PATHS.has(pathname)
  const title = resolveTitle(pathname)

  return (
    <header className="mobile-header">
      {isHome ? (
        <>
          <Link to={ROUTES.home} className="mobile-header__brand" aria-label="行吟博客首页">
            <BookOutlined style={{ fontSize: 20 }} />
            <span>行吟博客</span>
          </Link>
          <div style={{ flex: 1 }} />
          <div className="mobile-header__actions">
            <button type="button" className="mobile-header__icon-btn" aria-label="搜索" onClick={onSearch}>
              <SearchOutlined style={{ fontSize: 20 }} />
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="mobile-header__leading">
            {showBack ? (
              <button type="button" className="mobile-header__icon-btn" aria-label="返回" onClick={onBack}>
                <LeftOutlined style={{ fontSize: 18 }} />
              </button>
            ) : null}
          </div>
          <h1 className="mobile-header__title">{title}</h1>
          <div className="mobile-header__actions" style={{ minWidth: 44 }} />
        </>
      )}
      {pathname.startsWith('/articles/') ? <ReadingProgress /> : null}
    </header>
  )
}

export default function MobileLayout() {
  const navigate = useNavigate()
  const location = useLocation()
  const { pathname } = location
  const navigationType = useNavigationType()
  const isLoggedIn = useAuthStore((s) => s.isLoggedIn)
  const unread = useNotificationStore((s) => s.counts.unread)
  const online = useOnlineStatus()
  const scrollPositions = useRef(new Map<string, number>())

  useNotificationPolling(isLoggedIn)

  // 返回位置恢复：记录每个历史条目的滚动位置，POP 返回时等待内容渲染后恢复
  useEffect(() => {
    const previous = window.history.scrollRestoration
    window.history.scrollRestoration = 'manual'
    return () => {
      window.history.scrollRestoration = previous
    }
  }, [])

  useEffect(() => {
    const key = location.key
    const onScroll = () => {
      scrollPositions.current.set(key, window.scrollY)
    }
    window.addEventListener('scroll', onScroll, { passive: true })
    return () => {
      onScroll()
      window.removeEventListener('scroll', onScroll)
    }
  }, [location.key])

  useEffect(() => {
    // 新进入页面回到顶部；返回时恢复上次位置
    if (navigationType !== 'POP') {
      window.scrollTo(0, 0)
      return
    }
    const target = scrollPositions.current.get(location.key) ?? 0
    if (target <= 0) {
      window.scrollTo(0, 0)
      return
    }
    let attempts = 0
    const timer = window.setInterval(() => {
      const max = document.documentElement.scrollHeight - window.innerHeight
      attempts += 1
      // 内容高度足够或等待超过 2 秒后恢复，避免无限等待
      if (max >= target || attempts > 20) {
        window.scrollTo(0, Math.min(target, Math.max(0, max)))
        window.clearInterval(timer)
      }
    }, 100)
    return () => window.clearInterval(timer)
  }, [location.key, navigationType])

  const hideTabbar = shouldHideTabbar(pathname)
  const actionbar = showActionBar(pathname)

  const goBack = () => {
    const idx = (window.history.state as { idx?: number } | null)?.idx
    if (typeof idx === 'number' && idx > 0) navigate(-1)
    else navigate(ROUTES.home, { replace: true })
  }

  const tabs = useMemo(
    () => [
      {
        key: 'home',
        label: '首页',
        icon: <HomeOutlined style={{ fontSize: 20 }} />,
        to: ROUTES.home,
        active: pathname === ROUTES.home,
      },
      {
        key: 'search',
        label: '搜索',
        icon: <SearchOutlined style={{ fontSize: 19 }} />,
        to: ROUTES.search,
        active: pathname.startsWith('/search'),
      },
      {
        key: 'write',
        label: '写文章',
        icon: <EditOutlined style={{ fontSize: 19 }} />,
        to: ROUTES.write,
        active: pathname === ROUTES.write || pathname.startsWith('/edit/'),
      },
      {
        key: 'notifications',
        label: '通知',
        icon: <BellOutlined style={{ fontSize: 19 }} />,
        to: ROUTES.notifications,
        active: pathname === ROUTES.notifications,
      },
      {
        key: 'profile',
        label: '我的',
        icon: <UserOutlined style={{ fontSize: 19 }} />,
        // 未登录时由 RequireAuth 带上 from 跳转登录，登录后回到个人中心
        to: ROUTES.profile,
        active: pathname === ROUTES.profile || pathname.startsWith('/u/'),
      },
    ],
    [pathname],
  )

  // 未登录时不展示历史未读数，避免退出登录后徽标残留
  const displayUnread = isLoggedIn ? unread : 0

  return (
    <div className="mobile-shell">
      <MobileHeader
        pathname={pathname}
        onBack={goBack}
        onSearch={() => navigate(ROUTES.search)}
      />

      {!online ? (
        <div className="offline-banner" role="status">
          当前网络不可用，请检查连接后重试
        </div>
      ) : null}

      <main
        className={[
          'mobile-content',
          hideTabbar ? '' : 'mobile-content--tabbar',
          actionbar ? 'mobile-content--actionbar' : '',
        ]
          .filter(Boolean)
          .join(' ')}
      >
        <Suspense
          fallback={
            <div className="mobile-skeleton-card">
              <Skeleton active paragraph={{ rows: 4 }} />
            </div>
          }
        >
          <Outlet />
        </Suspense>
      </main>

      {!hideTabbar ? (
        <nav className="mobile-tabbar" aria-label="主导航">
          {tabs.map((tab) => (
            <Link
              key={tab.key}
              to={tab.to}
              className={`mobile-tabbar__item${tab.active ? ' is-active' : ''}`}
              aria-current={tab.active ? 'page' : undefined}
              aria-label={tab.label}
            >
              {tab.key === 'notifications' && displayUnread > 0 ? (
                <Badge count={displayUnread} size="small" overflowCount={99} offset={[5, -3]}>
                  {tab.icon}
                </Badge>
              ) : (
                tab.icon
              )}
              <span>{tab.label}</span>
            </Link>
          ))}
        </nav>
      ) : null}
    </div>
  )
}
