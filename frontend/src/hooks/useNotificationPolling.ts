/**
 * 移动端外壳的通知未读数轮询（与桌面端 NotificationBell 的 60 秒轮询保持一致）。
 * 未登录时不请求。
 */
import { useEffect } from 'react'
import { useNotificationStore } from '@/stores'

const POLL_INTERVAL = 60_000

export function useNotificationPolling(enabled: boolean): void {
  const fetchCounts = useNotificationStore((s) => s.fetchCounts)

  useEffect(() => {
    if (!enabled) return
    void fetchCounts(true)
    const timer = window.setInterval(() => {
      void fetchCounts(true)
    }, POLL_INTERVAL)
    return () => window.clearInterval(timer)
  }, [enabled, fetchCounts])
}
