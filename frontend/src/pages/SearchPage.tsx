/**
 * 搜索页（移动端搜索 Tab / 全站 /search 路由）。
 * - 搜索历史保存在 localStorage
 * - 结果复用无限滚动数据源，支持关键词高亮、空态与弱网重试
 */
import { useEffect, useState } from 'react'
import { Button, Input, Skeleton, Spin } from 'antd'
import { SearchOutlined } from '@ant-design/icons'
import { useSearchParams } from 'react-router-dom'
import MobileArticleCard from '@/components/mobile/MobileArticleCard'
import ArticleCard from '@/components/ArticleCard'
import { useInfiniteArticles } from '@/hooks/useInfiniteArticles'
import { useInfiniteScroll } from '@/hooks/useInfiniteScroll'
import { useIsMobile } from '@/hooks/useBreakpoint'

const HISTORY_KEY = 'blog.search.history'
const HISTORY_LIMIT = 10

function readHistory(): string[] {
  try {
    const raw = localStorage.getItem(HISTORY_KEY)
    if (!raw) return []
    const parsed: unknown = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((v): v is string => typeof v === 'string').slice(0, HISTORY_LIMIT) : []
  } catch {
    return []
  }
}

function writeHistory(items: string[]): void {
  try {
    localStorage.setItem(HISTORY_KEY, JSON.stringify(items.slice(0, HISTORY_LIMIT)))
  } catch {
    // Safari 隐私模式等场景写入失败时忽略
  }
}

export default function SearchPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const keyword = (searchParams.get('q') ?? searchParams.get('keyword') ?? '').trim()
  const isMobile = useIsMobile()
  const [input, setInput] = useState(keyword)
  const [history, setHistory] = useState<string[]>(() => readHistory())

  useEffect(() => {
    setInput(keyword)
  }, [keyword])

  const { items, total, loading, loadingMore, error, hasMore, loadMore, reload } = useInfiniteArticles({
    keyword,
    enabled: keyword.length > 0,
  })

  const sentinelRef = useInfiniteScroll(
    () => {
      void loadMore()
    },
    hasMore && !loading && !loadingMore,
  )

  const submitSearch = (value: string) => {
    const next = value.trim()
    if (!next) return
    const nextHistory = [next, ...history.filter((item) => item !== next)].slice(0, HISTORY_LIMIT)
    setHistory(nextHistory)
    writeHistory(nextHistory)
    if (next === keyword) {
      reload()
    } else {
      setSearchParams({ q: next })
    }
    window.scrollTo(0, 0)
  }

  const clearHistory = () => {
    setHistory([])
    try {
      localStorage.removeItem(HISTORY_KEY)
    } catch {
      // 忽略
    }
  }

  const renderResultCard = (article: (typeof items)[number]) =>
    isMobile ? (
      <MobileArticleCard key={article.publicId ?? article.id} article={article} highlight={keyword} />
    ) : (
      <ArticleCard key={article.publicId ?? article.id} article={article} />
    )

  return (
    <div style={{ maxWidth: 720, margin: '0 auto' }}>
        <Input.Search
          className="mobile-search-bar"
          size="large"
          value={input}
          onChange={(e) => setInput(e.target.value)}
          onSearch={submitSearch}
          placeholder="搜索文章标题、内容…"
          allowClear
          enterButton={<SearchOutlined />}
          aria-label="搜索文章"
          enterKeyHint="search"
        />

        {!keyword ? (
          history.length > 0 ? (
            <section style={{ marginTop: 16 }}>
              <div className="mobile-section-head">
                <span>搜索历史</span>
                <Button type="link" size="small" onClick={clearHistory}>
                  清空
                </Button>
              </div>
              <div className="mobile-search-history">
                {history.map((item) => (
                  <button key={item} type="button" className="mobile-chip" onClick={() => submitSearch(item)}>
                    {item}
                  </button>
                ))}
              </div>
            </section>
          ) : (
            <div className="mobile-empty" style={{ marginTop: 16 }}>
              <p className="mobile-empty__title">搜索文章</p>
              <p className="mobile-empty__desc">输入标题或内容关键词，找到你感兴趣的文章</p>
            </div>
          )
        ) : (
          <>
            <div className="mobile-section-head" style={{ marginTop: 16 }}>
              <span style={{ minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                搜索「{keyword}」
              </span>
              <span className="mobile-section-head__hint">{total} 篇结果</span>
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
                <p className="mobile-empty__title">搜索失败</p>
                <p className="mobile-empty__desc">网络似乎不太稳定，请稍后重试</p>
                <Button type="primary" onClick={reload}>
                  重新搜索
                </Button>
              </div>
            ) : items.length > 0 ? (
              <>
                {items.map(renderResultCard)}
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
                <p className="mobile-empty__title">没有找到相关文章</p>
                <p className="mobile-empty__desc">换个关键词试试吧</p>
              </div>
            )}
          </>
        )}
    </div>
  )
}
