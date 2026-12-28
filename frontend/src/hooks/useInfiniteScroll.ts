/**
 * 无限滚动哨兵：滚动到列表底部附近时触发加载下一页。
 * IntersectionObserver 不可用时（极老浏览器）不自动加载，页面仍可手动点击“加载更多”。
 */
import { useEffect, useRef } from 'react'
import type { RefObject } from 'react'

export function useInfiniteScroll(
  onLoadMore: () => void,
  canLoad: boolean,
  rootMargin = '240px',
): RefObject<HTMLDivElement | null> {
  const sentinelRef = useRef<HTMLDivElement | null>(null)
  const callbackRef = useRef(onLoadMore)
  callbackRef.current = onLoadMore

  useEffect(() => {
    const target = sentinelRef.current
    if (!target || !canLoad || typeof IntersectionObserver === 'undefined') return
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) callbackRef.current()
      },
      { rootMargin },
    )
    observer.observe(target)
    return () => observer.disconnect()
  }, [canLoad, rootMargin])

  return sentinelRef
}
