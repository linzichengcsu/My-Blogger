/**
 * 文章全局 store。
 * - 状态归属：列表数据由 `hooks/useArticles`（useArticleList / useAuthorArticles）
 *   在请求成功后统一 hydrate，页面不得自行调用 hydrateList 或写入列表数据。
 * - articleMap 只保存跨页共享的交互快照（点赞数 / 评论数 / isLiked），
 *   用于详情页点赞后同步列表卡片上的计数。
 * - 点赞状态跨页面同步（详情页点赞后，列表卡片上的点赞数也能立即更新）
 */
import { create } from 'zustand'
import type { ArticleListItemDTO } from '@/types'

/** 列表项与详情页共有的交互快照字段（列表项本身不含 isLiked） */
export interface ArticleInteraction {
  id: number
  likeCount?: number
  isLiked?: boolean
  commentCount?: number
  /** 本会话内由用户操作更新过的计数，避免列表重新加载时被缓存旧值覆盖 */
  likeCountLocal?: boolean
  commentCountLocal?: boolean
}

interface ArticleState {
  /** 按 articleId 缓存的文章交互状态（用于点赞数同步等场景） */
  articleMap: Record<number, ArticleInteraction>

  /** 更新单篇文章的局部字段（点赞后调用） */
  patchArticle: (id: number, patch: Partial<Omit<ArticleInteraction, 'id'>>) => void
  /** 批量写入文章列表（拉取列表后调用）；不覆盖已有的 isLiked */
  hydrateList: (list: ArticleListItemDTO[]) => void
}

export const useArticleStore = create<ArticleState>((set) => ({
  articleMap: {},

  patchArticle: (id, patch) => {
    set((s) => {
      const existing = s.articleMap[id]
      const next: ArticleInteraction = { ...(existing ?? { id }), ...patch }
      if (patch.likeCount !== undefined) {
        next.likeCountLocal = true
      }
      if (patch.commentCount !== undefined) {
        next.commentCountLocal = true
      }
      return {
        articleMap: {
          ...s.articleMap,
          [id]: next,
        },
      }
    })
  },

  hydrateList: (list) => {
    set((s) => {
      const next = { ...s.articleMap }
      for (const a of list) {
        if (a.id == null) continue
        const existing = next[a.id]
        next[a.id] = {
          id: a.id,
          // 用户刚在详情页点过赞/发过评论时，列表缓存可能仍是旧值，优先保留本地结果
          likeCount: existing?.likeCountLocal ? existing.likeCount : a.likeCount,
          commentCount: existing?.commentCountLocal ? existing.commentCount : a.commentCount,
          likeCountLocal: existing?.likeCountLocal,
          commentCountLocal: existing?.commentCountLocal,
          // 列表接口不返回 isLiked，保留已有值避免覆盖详情页刚同步的状态
          isLiked: existing?.isLiked,
        }
      }
      return { articleMap: next }
    })
  },
}))
