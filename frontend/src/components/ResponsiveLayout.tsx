/**
 * 按视口切换全站外壳：手机用 MobileLayout，桌面/平板沿用 SiteLayout。
 * 路由与业务页面不感知外壳差异，Outlet 内仍是同一套页面。
 */
import SiteLayout from '@/components/SiteLayout'
import MobileLayout from '@/layouts/MobileLayout'
import { useIsMobile } from '@/hooks/useBreakpoint'

export default function ResponsiveLayout() {
  const isMobile = useIsMobile()
  return isMobile ? <MobileLayout /> : <SiteLayout />
}
