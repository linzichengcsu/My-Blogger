/**
 * 服务端分页列表 Hook。
 * - deps（关键词 / 作用域等）变化时重置到 initialPage 并重新加载
 * - 用请求序号丢弃过期响应，翻页过快也不会出现旧数据覆盖新数据
 * - 与页面原有的 try/finally 行为一致：加载失败时保留上一次的数据
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import type { PageResponse } from '@/types'

export interface PagedRequestOptions {
  pageSize?: number
  initialPage?: number
  /** 变化时重置页码并重新加载（如关键词、查询作用域） */
  deps?: unknown[]
}

export interface PagedRequestResult<T> {
  data: PageResponse<T> | null
  loading: boolean
  page: number
  setPage: (page: number) => void
  reload: () => void
}

function depsChanged(prev: unknown[], next: unknown[]): boolean {
  return prev.length !== next.length || next.some((value, index) => !Object.is(value, prev[index]))
}

export function usePagedRequest<T>(
  fetcher: (page: number, size: number) => Promise<PageResponse<T>>,
  options: PagedRequestOptions = {},
): PagedRequestResult<T> {
  const { pageSize = 10, initialPage = 0, deps = [] } = options
  const [data, setData] = useState<PageResponse<T> | null>(null)
  const [loading, setLoading] = useState(true)
  const [page, setPageValue] = useState(initialPage)
  const [reloadTick, setReloadTick] = useState(0)
  const fetcherRef = useRef(fetcher)
  const seqRef = useRef(0)
  const depsRef = useRef(deps)

  fetcherRef.current = fetcher

  // deps 变化时在渲染阶段回到首页，避免先请求旧页码再请求新页码
  if (depsChanged(depsRef.current, deps)) {
    depsRef.current = deps
    setPageValue(initialPage)
  }

  const setPage = useCallback((next: number) => setPageValue(next), [])
  const reload = useCallback(() => setReloadTick((tick) => tick + 1), [])

  useEffect(() => {
    const seq = ++seqRef.current
    let active = true

    setLoading(true)

    const load = async () => {
      try {
        const result = await fetcherRef.current(page, pageSize)
        if (!active || seq !== seqRef.current) return
        setData(result)
      } catch {
        // 错误交给页面处理（与改造前一致：失败时保留上一页数据）
      } finally {
        if (!active || seq !== seqRef.current) return
        setLoading(false)
      }
    }

    void load()

    return () => {
      active = false
    }
  }, [page, pageSize, reloadTick, ...deps])

  return { data, loading, page, setPage, reload }
}
