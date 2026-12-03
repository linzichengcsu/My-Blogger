/**
 * 一次性异步数据加载 Hook。
 * - 依赖变化时重新加载，用请求序号丢弃过期响应，避免竞态
 * - 组件卸载（或依赖切换）后不再 setState
 * - 不在 Hook 内弹 message，错误通过 error 暴露，由页面自行处理
 */
import { useCallback, useEffect, useRef, useState } from 'react'

export interface AsyncDataResult<T> {
  data: T | null
  loading: boolean
  error: unknown
  reload: () => void
}

export function useAsyncData<T>(loader: () => Promise<T>, deps: unknown[] = []): AsyncDataResult<T> {
  const [data, setData] = useState<T | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<unknown>(null)
  const [reloadTick, setReloadTick] = useState(0)
  const loaderRef = useRef(loader)
  const seqRef = useRef(0)

  // loader 通常是内联箭头函数，每次渲染都会变；用 ref 读取最新实现，避免把它放进依赖
  loaderRef.current = loader

  const reload = useCallback(() => setReloadTick((tick) => tick + 1), [])

  useEffect(() => {
    const seq = ++seqRef.current
    let active = true

    setLoading(true)
    setError(null)

    const load = async () => {
      try {
        const result = await loaderRef.current()
        if (!active || seq !== seqRef.current) return
        setData(result)
      } catch (err) {
        if (!active || seq !== seqRef.current) return
        setError(err)
      } finally {
        if (!active || seq !== seqRef.current) return
        setLoading(false)
      }
    }

    void load()

    return () => {
      active = false
    }
    // 依赖由调用方显式传入，loader 已通过 ref 读取
  }, [reloadTick, ...deps])

  return { data, loading, error, reload }
}
