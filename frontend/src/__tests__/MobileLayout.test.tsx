import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'

const { authState, notificationState } = vi.hoisted(() => ({
  authState: {
    isLoggedIn: false,
    isAdmin: false,
    user: null as null | { displayName?: string; username?: string },
    logout: vi.fn(),
  },
  notificationState: {
    counts: { unread: 0, total: 0 },
    notifications: [],
    loading: false,
    fetchCounts: vi.fn(),
    fetchList: vi.fn(),
    markAllRead: vi.fn(),
    markOneRead: vi.fn(),
    refresh: vi.fn(),
  },
}))

vi.mock('@/stores', () => ({
  useAuthStore: (selector: (s: typeof authState) => unknown) => selector(authState),
  useNotificationStore: (selector: (s: typeof notificationState) => unknown) =>
    selector(notificationState),
}))

import MobileLayout from '@/layouts/MobileLayout'

const originalWidth = window.innerWidth

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<MobileLayout />}>
          <Route index element={<div>home-outlet</div>} />
          <Route path="search" element={<div>search-outlet</div>} />
          <Route path="articles/:id" element={<div>article-outlet</div>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  )
}

beforeEach(() => {
  Object.defineProperty(window, 'innerWidth', { configurable: true, writable: true, value: 390 })
  authState.isLoggedIn = false
  authState.isAdmin = false
  authState.user = null
  notificationState.counts = { unread: 0, total: 0 }
  notificationState.fetchCounts.mockReset()
})

afterEach(() => {
  Object.defineProperty(window, 'innerWidth', { configurable: true, writable: true, value: originalWidth })
})

describe('MobileLayout', () => {
  it('展示顶部品牌与 5 个底部 Tab', () => {
    renderAt('/')

    expect(screen.getByRole('link', { name: '行吟博客首页' })).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: '主导航' })
    expect(within(nav).getByRole('link', { name: '首页' })).toHaveAttribute('aria-current', 'page')
    for (const label of ['搜索', '写文章', '通知', '我的']) {
      expect(within(nav).getByRole('link', { name: label })).toBeInTheDocument()
    }
    expect(nav.querySelectorAll('.mobile-tabbar__item')).toHaveLength(5)
  })

  it('未登录时「我的」仍指向 /profile，由路由守卫处理', () => {
    renderAt('/')
    const nav = screen.getByRole('navigation', { name: '主导航' })
    expect(within(nav).getByRole('link', { name: '我的' })).toHaveAttribute('href', '/profile')
  })

  it('已登录时通知 Tab 展示未读徽标', () => {
    authState.isLoggedIn = true
    notificationState.counts = { unread: 7, total: 9 }
    renderAt('/')

    const nav = screen.getByRole('navigation', { name: '主导航' })
    expect(within(nav).getByText('7')).toBeInTheDocument()
  })

  it('文章详情页隐藏底部 Tab，改由页面底部操作栏承载交互', () => {
    renderAt('/articles/pub-1')

    expect(screen.getByText('article-outlet')).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '主导航' })).not.toBeInTheDocument()
  })
})
