/**
 * 应用根组件：路由表 + 登录守卫 + Ant Design 全局配置。
 *
 * 路由按页面懒加载（M4），所有页面共用 ResponsiveLayout：
 * 手机使用 MobileLayout（顶部栏 + 底部 Tab），桌面/平板沿用 SiteLayout。
 * 登录态已从 AuthContext 迁移为 Zustand authStore（stores/authStore.ts）。
 */
import { lazy, useEffect } from 'react'
import { BrowserRouter, Navigate, Outlet, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { App as AntdApp, Button, ConfigProvider, Result, Spin, theme } from 'antd'
import zhCN from 'antd/locale/zh_CN'
import ResponsiveLayout from '@/components/ResponsiveLayout'
import { useAuthStore } from '@/stores'
import { setUnauthorizedHandler } from '@/api'
import { ROUTES } from '@/constants/routes'

const HomePage = lazy(() => import('@/pages/HomePage'))
const ArticleDetailPage = lazy(() => import('@/pages/ArticleDetailPage'))
const ProfilePage = lazy(() => import('@/pages/ProfilePage'))
const MessagesPage = lazy(() => import('@/pages/MessagesPage'))
const WritePage = lazy(() => import('@/pages/WritePage'))
const SearchPage = lazy(() => import('@/pages/SearchPage'))
const NotificationsPage = lazy(() => import('@/pages/NotificationsPage'))
const LoginPage = lazy(() => import('@/pages/AuthPage').then((m) => ({ default: m.LoginPage })))
const RegisterPage = lazy(() => import('@/pages/AuthPage').then((m) => ({ default: m.RegisterPage })))
const ForgotPasswordPage = lazy(() =>
  import('@/pages/AuthPage').then((m) => ({ default: m.ForgotPasswordPage })),
)
const AdminLayout = lazy(() => import('@/pages/admin/AdminLayout'))
const DashboardPage = lazy(() => import('@/pages/admin/DashboardPage'))
const ArticleManagePage = lazy(() => import('@/pages/admin/ArticleManagePage'))
const CategoryManagePage = lazy(() => import('@/pages/admin/CategoryManagePage'))
const CommentManagePage = lazy(() => import('@/pages/admin/CommentManagePage'))
const UserManagePage = lazy(() => import('@/pages/admin/UserManagePage'))

/** 当前地址（含查询参数），用于登录后回到原页面 */
function currentPath(pathname: string, search: string): string {
  return `${pathname}${search}`
}

/** 401 刷新失败后的统一处理：清状态并跳登录页，保留当前页面参数 */
function AuthBridge() {
  const navigate = useNavigate()
  const location = useLocation()
  const setUser = useAuthStore((s) => s.setUser)
  useEffect(() => {
    setUnauthorizedHandler(() => {
      setUser(null)
      if (location.pathname !== ROUTES.login) {
        navigate(ROUTES.login, {
          state: { from: currentPath(location.pathname, location.search) },
          replace: true,
        })
      }
    })
    return () => setUnauthorizedHandler(null)
  }, [navigate, setUser, location.pathname, location.search])
  return null
}

function FullScreenLoading() {
  return (
    <div style={{ display: 'flex', minHeight: '60vh', alignItems: 'center', justifyContent: 'center' }}>
      <Spin size="large" />
    </div>
  )
}

/** 登录守卫：未登录时带上当前路径，登录后可回到原页面 */
function RequireAuth() {
  const isLoggedIn = useAuthStore((s) => s.isLoggedIn)
  const loading = useAuthStore((s) => s.loading)
  const location = useLocation()
  if (loading) return <FullScreenLoading />
  return isLoggedIn ? (
    <Outlet />
  ) : (
    <Navigate
      to={ROUTES.login}
      state={{ from: currentPath(location.pathname, location.search) }}
      replace
    />
  )
}

/** 管理员守卫 */
function RequireAdmin() {
  const isAdmin = useAuthStore((s) => s.isAdmin)
  const loading = useAuthStore((s) => s.loading)
  if (loading) return <FullScreenLoading />
  return isAdmin ? <Outlet /> : <Navigate to={ROUTES.home} replace />
}

function NotFound() {
  const navigate = useNavigate()
  return (
    <Result
      status="404"
      title="404"
      subTitle="页面走丢了，看看其他文章吧"
      extra={<Button type="primary" onClick={() => navigate(ROUTES.home)}>返回首页</Button>}
    />
  )
}

/** 在应用最顶层初始化 authStore（恢复登录态），结束后才渲染路由守卫 */
function AppBootstrap({ children }: { children: React.ReactNode }) {
  const loading = useAuthStore((s) => s.loading)
  const init = useAuthStore((s) => s.init)

  useEffect(() => {
    void init()
  }, [init])

  if (loading) return <FullScreenLoading />
  return <>{children}</>
}

export default function App() {
  return (
    <ConfigProvider
      locale={zhCN}
      theme={{
        token: {
          colorPrimary: '#fa541c',
          borderRadius: 8,
          fontFamily: '-apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif',
        },
        components: {
          Layout: { headerBg: '#ffffff', headerHeight: 60 },
        },
        algorithm: theme.defaultAlgorithm,
      }}
    >
      <AntdApp>
        <BrowserRouter>
          <AppBootstrap>
            <AuthBridge />
            <Routes>
              <Route element={<ResponsiveLayout />}>
                <Route index element={<HomePage />} />
                <Route path="search" element={<SearchPage />} />
                <Route path="articles/:id" element={<ArticleDetailPage />} />
                <Route path="u/:userId" element={<ProfilePage />} />
                <Route path="login" element={<LoginPage />} />
                <Route path="register" element={<RegisterPage />} />
                <Route path="forgot-password" element={<ForgotPasswordPage />} />

                <Route element={<RequireAuth />}>
                  <Route path="profile" element={<ProfilePage />} />
                  <Route path="notifications" element={<NotificationsPage />} />
                  <Route path="messages" element={<MessagesPage />} />
                  <Route path="messages/:publicId" element={<MessagesPage />} />
                  <Route path="write" element={<WritePage />} />
                  <Route path="edit/:id" element={<WritePage />} />

                  <Route path="admin" element={<RequireAdmin />}>
                    <Route element={<AdminLayout />}>
                      <Route index element={<Navigate to="dashboard" replace />} />
                      <Route path="dashboard" element={<DashboardPage />} />
                      <Route path="articles" element={<ArticleManagePage />} />
                      <Route path="categories" element={<CategoryManagePage />} />
                      <Route path="comments" element={<CommentManagePage />} />
                      <Route path="users" element={<UserManagePage />} />
                    </Route>
                  </Route>
                </Route>

                <Route path="*" element={<NotFound />} />
              </Route>
            </Routes>
          </AppBootstrap>
        </BrowserRouter>
      </AntdApp>
    </ConfigProvider>
  )
}
