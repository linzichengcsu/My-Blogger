/**
 * 文章顶级评论列表 Hook。
 * 评论接口需要登录：enabled=false（未登录）时不发请求、也不清空已有数据，
 * 与详情页“未登录只展示登录引导”的既有行为保持一致。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { getTopLevelComments } from '@/api'
import type { CommentDTO, PageResponse } from '@/types'

const COMMENT_PAGE_SIZE = 10

export interface TopLevelCommentsResult {
  data: PageResponse<CommentDTO> | null
  loading: boolean
  page: number
  setPage: (page: number) => void
  reload: () => void
}

export function useTopLevelComments(articleId: number, enabled: boolean): TopLevelCommentsResult {
  const [data, setData] = useState<PageResponse<CommentDTO> | null>(null)
  const [loading, setLoading] = useState(false)
  const [page, setPageValue] = useState(0)
  const [reloadTick, setReloadTick] = useState(0)
  const seqRef = useRef(0)

  const setPage = useCallback((next: number) => setPageValue(next), [])
  const reload = useCallback(() => setReloadTick((tick) => tick + 1), [])

  useEffect(() => {
    if (!enabled) return
    const seq = ++seqRef.current
    let active = true

    setLoading(true)

    const load = async () => {
      try {
        const result = await getTopLevelComments(articleId, {
          page,
          size: COMMENT_PAGE_SIZE,
          sortBy: 'createdAt',
          sortDirection: 'desc',
        })
        if (!active || seq !== seqRef.current) return
        setData(result)
      } catch {
        if (!active || seq !== seqRef.current) return
        setData(null)
      } finally {
        if (!active || seq !== seqRef.current) return
        setLoading(false)
      }
    }

    void load()

    return () => {
      active = false
    }
  }, [articleId, page, enabled, reloadTick])

  return { data, loading, page, setPage, reload }
}
