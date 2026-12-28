/**
 * 全站统一断点判断（对应 docs/mobile-development-plan.md 5.4）。
 *
 * - xs:  < 576px   单列 + 底部 Tab
 * - sm:  576–767px 单列加宽
 * - md:  768–1023px 双列 / 窄侧栏
 * - lg+: >= 1024px 桌面布局
 *
 * 通过监听 window.resize 计算，避免在每个组件里重复注册 matchMedia 监听。
 */
import { useEffect, useState } from 'react'

export type Breakpoint = 'xs' | 'sm' | 'md' | 'lg'

/** 布局切换到移动端外壳的宽度上限（小于 768px） */
export const MOBILE_MAX_WIDTH = 768
/** 桌面布局起点（>= 1024px） */
export const DESKTOP_MIN_WIDTH = 1024

export function resolveBreakpoint(width: number): Breakpoint {
  if (width < 576) return 'xs'
  if (width < MOBILE_MAX_WIDTH) return 'sm'
  if (width < DESKTOP_MIN_WIDTH) return 'md'
  return 'lg'
}

function readViewportWidth(): number {
  if (typeof window === 'undefined') return DESKTOP_MIN_WIDTH
  return window.innerWidth || document.documentElement.clientWidth || DESKTOP_MIN_WIDTH
}

/** 当前断点 */
export function useBreakpoint(): Breakpoint {
  const [breakpoint, setBreakpoint] = useState<Breakpoint>(() => resolveBreakpoint(readViewportWidth()))

  useEffect(() => {
    const update = () => setBreakpoint(resolveBreakpoint(readViewportWidth()))
    update()
    window.addEventListener('resize', update)
    window.addEventListener('orientationchange', update)
    return () => {
      window.removeEventListener('resize', update)
      window.removeEventListener('orientationchange', update)
    }
  }, [])

  return breakpoint
}

/** 是否需要使用移动端外壳（< 768px）。桌面端与平板保持原有布局。 */
export function useIsMobile(): boolean {
  const breakpoint = useBreakpoint()
  return breakpoint === 'xs' || breakpoint === 'sm'
}
