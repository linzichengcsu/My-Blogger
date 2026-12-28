/**
 * 移动端信息流 / 搜索结果：按页累积的无限滚动数据源。
 * 复用现有 REST 分页接口（page/size），不新增后端能力。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { getArticleList, searchArticles } from '@/api'
import { useArticleStore } from '@/stores'
import type { ArticleListItemDTO, PageResponse } from '@/types'

export const INFINITE_PAGE_SIZE = 8

export interface InfiniteArticlesOptions {
  keyword?: string
  size?: number
  /** 为 false 时不请求（例如搜索页尚未输入关键词） */
  enabled?: boolean
}

export interface InfiniteArticlesResult {
  items: ArticleListItemDTO[]
  total: number
  loading: boolean
  loadingMore: boolean
  error: unknown
  hasMore: boolean
  loadMore: () => Promise<void>
  reload: () => void
}

function dedupeAppend(prev: ArticleListItemDTO[], next: ArticleListItemDTO[]): ArticleListItemDTO[] {
  const seen = new Set(prev.map((item) => item.publicId ?? `id:${item.id}`))
  const appended = next.filter((item) => {
    const key = item.publicId ?? `id:${item.id}`
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
  return [...prev, ...appended]
}

export function useInfiniteArticles({
  keyword = '',
  size = INFINITE_PAGE_SIZE,
  enabled = true,
}: InfiniteArticlesOptions = {}): InfiniteArticlesResult {
  const [items, setItems] = useState<ArticleListItemDTO[]>([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(enabled)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [reloadTick, setReloadTick] = useState(0)

  const seqRef = useRef(0)
  const busyRef = useRef(false)
  const keywordRef = useRef(keyword)
  keywordRef.current = keyword

  const fetchPage = useCallback(
    (nextPage: number): Promise<PageResponse<ArticleListItemDTO>> => {
      const query = { page: nextPage, size, sortBy: 'createdAt', sortDirection: 'desc' as const }
      return keywordRef.current
        ? searchArticles(keywordRef.current, query)
        : getArticleList(query)
    },
    [size],
  )

  // 关键词/页大小/手动刷新变化时重新加载第一页
  useEffect(() => {
    const seq = ++seqRef.current
    if (!enabled) {
      busyRef.current = false
      setLoading(false)
      setLoadingMore(false)
      setItems([])
      setTotal(0)
      setHasMore(false)
      setError(null)
      return
    }
    let active = true
    busyRef.current = true
    setLoading(true)
    setError(null)
    setLoadingMore(false)

    const load = async () => {
      try {
        const res = await fetchPage(0)
        if (!active || seq !== seqRef.current) return
        const content = res.content ?? []
        setItems(content)
        setTotal(res.totalElements ?? 0)
        setPage(0)
        setHasMore((res.totalPages ?? 1) > 1 && content.length > 0)
        useArticleStore.getState().hydrateList(content)
      } catch (err) {
        if (!active || seq !== seqRef.current) return
        setError(err)
        setItems([])
        setTotal(0)
        setHasMore(false)
      } finally {
        if (active && seq === seqRef.current) {
          setLoading(false)
          busyRef.current = false
        }
      }
    }

    void load()
    return () => {
      active = false
    }
  }, [enabled, fetchPage, keyword, reloadTick])

  const loadMore = useCallback(async () => {
    if (busyRef.current || !hasMore) return
    const seq = seqRef.current
    const nextPage = page + 1
    busyRef.current = true
    setLoadingMore(true)
    setError(null)
    try {
      const res = await fetchPage(nextPage)
      if (seq !== seqRef.current) return
      const content = res.content ?? []
      setItems((prev) => dedupeAppend(prev, content))
      setPage(nextPage)
      setTotal(res.totalElements ?? 0)
      setHasMore(nextPage + 1 < (res.totalPages ?? 1) && content.length > 0)
    } catch (err) {
      if (seq === seqRef.current) setError(err)
    } finally {
      if (seq === seqRef.current) {
        setLoadingMore(false)
        busyRef.current = false
      }
    }
  }, [fetchPage, hasMore, page])

  const reload = useCallback(() => setReloadTick((tick) => tick + 1), [])

  return { items, total, loading, loadingMore, error, hasMore, loadMore, reload }
}
