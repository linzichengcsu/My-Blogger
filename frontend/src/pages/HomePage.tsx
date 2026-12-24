/**
 * 首页自适应入口：
 * - < 768px：懒加载移动端信息流（单列 + 无限滚动）
 * - 桌面/平板：懒加载原有桌面双栏首页
 *
 * 两套页面共用同一路由与数据层，桌面端现有体验保持不变。
 */
import { lazy, Suspense } from 'react'
import { Skeleton } from 'antd'
import { useIsMobile } from '@/hooks/useBreakpoint'

const DesktopHomePage = lazy(() => import('./HomePageDesktop'))
const MobileHomePage = lazy(() => import('./mobile/MobileHomePage'))

function HomeFallback() {
  return (
    <>
      {[0, 1, 2].map((i) => (
        <div key={i} className="mobile-skeleton-card" style={{ background: '#fff', padding: 24, marginBottom: 16, borderRadius: 8 }}>
          <Skeleton active avatar paragraph={{ rows: 3 }} />
        </div>
      ))}
    </>
  )
}

export default function HomePage() {
  const isMobile = useIsMobile()
  return (
    <Suspense fallback={<HomeFallback />}>
      {isMobile ? <MobileHomePage /> : <DesktopHomePage />}
    </Suspense>
  )
}
