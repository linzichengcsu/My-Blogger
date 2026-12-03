/**
 * 文章列表数据 Hook（P1-8：列表状态归属统一收敛到此处）。
 * - useArticleList：首页信息流（keyword 有值时走搜索接口）
 * - useAuthorArticles：作者文章列表（每页 8 条，与个人主页保持一致）
 * 两个 Hook 都在请求成功后调用 articleStore.hydrateList，页面不再自行写入。
 */
import { getArticleList, getArticlesByAuthor, searchArticles } from '@/api'
import { useArticleStore } from '@/stores'
import { useAsyncData } from './useAsyncData'
import { usePagedRequest } from './usePagedRequest'
import type { ArticleListItemDTO, PageResponse } from '@/types'

const ARTICLE_PAGE_SIZE = 8

export interface ArticleListParams {
  keyword?: string
  /** 页码，从 0 开始（首页由 URL 派生） */
  page: number
  size?: number
}

export interface ArticleListResult {
  data: PageResponse<ArticleListItemDTO> | null
  loading: boolean
  error: unknown
  reload: () => void
}

export interface AuthorArticlesResult {
  data: PageResponse<ArticleListItemDTO> | null
  loading: boolean
  page: number
  setPage: (page: number) => void
  reload: () => void
}

/** 首页文章列表：keyword 为空时取最新列表，否则走搜索 */
export function useArticleList({ keyword = '', page, size = ARTICLE_PAGE_SIZE }: ArticleListParams): ArticleListResult {
  const { data, loading, error, reload } = useAsyncData(async () => {
    const query = { page, size, sortBy: 'createdAt', sortDirection: 'desc' as const }
    const res = keyword
      ? await searchArticles(keyword, query)
      : await getArticleList(query)
    useArticleStore.getState().hydrateList(res.content)
    return res
  }, [keyword, page, size])

  return { data, loading, error, reload }
}

/** 作者文章列表（个人主页 / 公开主页共用） */
export function useAuthorArticles(userId: number): AuthorArticlesResult {
  return usePagedRequest<ArticleListItemDTO>(
    async (page, size) => {
      const res = await getArticlesByAuthor(userId, {
        page,
        size,
        sortBy: 'createdAt',
        sortDirection: 'desc',
      })
      useArticleStore.getState().hydrateList(res.content)
      return res
    },
    { pageSize: ARTICLE_PAGE_SIZE, deps: [userId] },
  )
}
