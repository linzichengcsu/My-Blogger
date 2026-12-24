/**
 * 移动端信息流卡片：
 * - 顶部作者行、标题两行截断、摘要两行截断
 * - 封面统一 16:9 比例并懒加载，避免弱网下布局抖动
 * - 底部互动数据与全局 articleStore 保持同步
 */
import { Avatar, Tag } from 'antd'
import { CommentOutlined, LikeOutlined } from '@ant-design/icons'
import { Link } from 'react-router-dom'
import type { ArticleListItemDTO } from '@/types'
import { ROUTES } from '@/constants/routes'
import { useArticleStore } from '@/stores'
import { displayName, fileUrl, fromNow, truncate } from '@/utils'
import HighlightText from '@/components/HighlightText'

export default function MobileArticleCard({
  article,
  highlight,
}: {
  article: ArticleListItemDTO
  /** 搜索结果关键词，传入后高亮标题与摘要 */
  highlight?: string
}) {
  const author = article.author
  const interaction = useArticleStore((s) =>
    article.id == null ? undefined : s.articleMap[article.id],
  )
  const likeCount = interaction?.likeCount ?? article.likeCount ?? 0
  const commentCount = interaction?.commentCount ?? article.commentCount ?? 0
  const authorName = displayName(author?.displayName, author?.username)
  const articlePath = ROUTES.article(article.publicId ?? '')

  return (
    <article className="mobile-article-card">
      {author && (
        <div className="mobile-article-card__author">
          {author.publicId ? (
            <Link to={ROUTES.user(author.publicId)} aria-label={`查看 ${authorName} 的主页`}>
              <Avatar size={26} src={fileUrl(author.avatar)} style={{ backgroundColor: '#fa541c' }}>
                {authorName.slice(0, 1)}
              </Avatar>
            </Link>
          ) : (
            <Avatar size={26} src={fileUrl(author.avatar)} style={{ backgroundColor: '#fa541c' }}>
              {authorName.slice(0, 1)}
            </Avatar>
          )}
          {author.publicId ? (
            <Link to={ROUTES.user(author.publicId)}>{authorName}</Link>
          ) : (
            <span>{authorName}</span>
          )}
          <span>{fromNow(article.createdAt)}</span>
        </div>
      )}

      <Link to={articlePath} style={{ color: 'inherit', textDecoration: 'none' }}>
        <h3 className="mobile-article-card__title">
          <HighlightText text={article.title} keyword={highlight} />
        </h3>
        <p className="mobile-article-card__summary">
          <HighlightText
            text={truncate(article.summary, 120) || '这个作者很懒，还没有写摘要~'}
            keyword={highlight}
          />
        </p>
        {article.coverImage && (
          <span className="mobile-article-card__cover">
            <img
              src={fileUrl(article.coverImage)}
              alt={article.title ?? '文章封面'}
              loading="lazy"
              decoding="async"
            />
          </span>
        )}
      </Link>

      {(article.categories?.length || article.tags?.length) && (
        <div className="mobile-article-card__tags">
          {article.categories?.slice(0, 2).map((c) => (
            <Tag key={c.id} color="orange" style={{ marginInlineEnd: 0 }}>
              {c.name}
            </Tag>
          ))}
          {article.tags?.slice(0, 2).map((t) => (
            <Tag key={t} color="blue" style={{ marginInlineEnd: 0 }}>
              {t}
            </Tag>
          ))}
        </div>
      )}

      <div className="mobile-article-card__meta">
        <span aria-label={`点赞 ${likeCount}`}>
          <LikeOutlined /> {likeCount}
        </span>
        <span aria-label={`评论 ${commentCount}`}>
          <CommentOutlined /> {commentCount}
        </span>
      </div>
    </article>
  )
}
