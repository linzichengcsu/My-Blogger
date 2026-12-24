/**
 * 移动端首页：单列信息流 + 无限滚动（设计规划 M2）。
 * - 顶部品牌区 / 搜索入口
 * - 热门收藏夹横向滑动
 * - 单列卡片，触底自动加载下一页
 * 搜索关键词沿用 ?keyword= 参数，兼容从桌面端分享过来的链接。
 */
import { useMemo } from 'react'
import { Button, Skeleton, Spin } from 'antd'
import { EditOutlined, SearchOutlined } from '@ant-design/icons'
import { useNavigate, useSearchParams } from 'react-router-dom'
import MobileArticleCard from '@/components/mobile/MobileArticleCard'
import { useInfiniteArticles } from '@/hooks/useInfiniteArticles'
import { useInfiniteScroll } from '@/hooks/useInfiniteScroll'
import { useAuthStore } from '@/stores'
import { ROUTES } from '@/constants/routes'

export default function MobileHomePage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const keyword = searchParams.get('keyword') ?? ''
  const isLoggedIn = useAuthStore((s) => s.isLoggedIn)

  const { items, total, loading, loadingMore, error, hasMore, loadMore, reload } =
    useInfiniteArticles({ keyword })

  const sentinelRef = useInfiniteScroll(
    () => {
      void loadMore()
    },
    hasMore && !loading && !loadingMore,
  )

  /** 从已加载文章中聚合热门收藏夹 */
  const hotCategories = useMemo(() => {
    const counter = new Map<string, number>()
    items.forEach((a) =>
      a.categories?.forEach((c) => {
        if (c.name) counter.set(c.name, (counter.get(c.name) ?? 0) + 1)
      }),
    )
    return [...counter.entries()].sort((x, y) => y[1] - x[1]).slice(0, 8)
  }, [items])

  const openSearch = () => navigate(ROUTES.search)

  return (
    <div className="mobile-home">
      {keyword ? (
        <div className="mobile-section-head">
          <span style={{ minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
            搜索「{keyword}」
          </span>
          <span className="mobile-section-head__hint">{total} 篇结果</span>
        </div>
      ) : (
        <section className="mobile-hero" aria-label="行吟博客">
          <h1 className="mobile-hero__title">行吟博客</h1>
          <p className="mobile-hero__subtitle">记录技术与生活，遇见值得读的文字</p>
          <button type="button" className="mobile-search-pill" onClick={openSearch}>
            <SearchOutlined />
            <span>搜索文章标题、内容…</span>
          </button>
        </section>
      )}

      {!keyword && hotCategories.length > 0 && (
        <div className="mobile-chip-row" role="list" aria-label="热门收藏夹">
          {hotCategories.map(([name]) => (
            <button
              key={name}
              type="button"
              role="listitem"
              className="mobile-chip"
              onClick={() => navigate(`${ROUTES.search}?q=${encodeURIComponent(name)}`)}
            >
              #{name}
            </button>
          ))}
        </div>
      )}

      <div className="mobile-section-head">
        <span>{keyword ? '搜索结果' : '最新文章'}</span>
        <span className="mobile-section-head__hint">{total > 0 ? `共 ${total} 篇` : ''}</span>
      </div>

      {loading ? (
        <>
          {[0, 1, 2].map((i) => (
            <div key={i} className="mobile-skeleton-card">
              <Skeleton active avatar paragraph={{ rows: 3 }} />
            </div>
          ))}
        </>
      ) : error && items.length === 0 ? (
        <div className="mobile-empty">
          <p className="mobile-empty__title">加载失败</p>
          <p className="mobile-empty__desc">网络似乎不太稳定，请稍后重试</p>
          <Button type="primary" onClick={reload}>
            重新加载
          </Button>
        </div>
      ) : items.length > 0 ? (
        <>
          {items.map((article) => (
            <MobileArticleCard key={article.publicId ?? article.id} article={article} />
          ))}
          <div ref={sentinelRef} className="mobile-feed-sentinel" aria-live="polite">
            {loadingMore ? (
              <>
                <Spin size="small" />
                <span style={{ marginLeft: 8 }}>加载中…</span>
              </>
            ) : hasMore ? (
              error ? (
                <button type="button" className="mobile-chip" onClick={() => void loadMore()}>
                  加载失败，点击重试
                </button>
              ) : (
                '继续上滑加载更多'
              )
            ) : (
              '已经到底啦'
            )}
          </div>
        </>
      ) : (
        <div className="mobile-empty">
          <p className="mobile-empty__title">{keyword ? '没有找到相关文章' : '还没有文章'}</p>
          <p className="mobile-empty__desc">
            {keyword ? '换个关键词试试吧' : '快来发布第一篇吧'}
          </p>
          {keyword ? (
            <Button onClick={() => navigate(ROUTES.search)}>重新搜索</Button>
          ) : isLoggedIn ? (
            <Button type="primary" icon={<EditOutlined />} onClick={() => navigate(ROUTES.write)}>
              写文章
            </Button>
          ) : null}
        </div>
      )}
    </div>
  )
}
