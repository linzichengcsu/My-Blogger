/**
 * 文章详情：正文（Markdown）+ 点赞 + 评论区。
 * 评论接口需要登录，未登录显示引导；评论/回复项作为文件内组件，不再拆分子文件。
 */
import { useEffect, useRef, useState } from 'react'
import {
  Alert,
  Avatar,
  Button,
  Card,
  Divider,
  Empty,
  Input,
  Pagination,
  Popconfirm,
  Popover,
  Skeleton,
  Space,
  Tag,
  Typography,
  message,
} from 'antd'
import {
  CommentOutlined,
  DeleteOutlined,
  LikeFilled,
  LikeOutlined,
  SendOutlined,
  ShareAltOutlined,
  StarOutlined,
} from '@ant-design/icons'
import { Link, useNavigate, useParams } from 'react-router-dom'
import MarkdownView from '@/components/MarkdownView'
import ShareButton from '@/components/mobile/ShareButton'
import { useIsMobile } from '@/hooks/useBreakpoint'
import {
  createComment,
  deleteComment,
  getArticleByPublicId,
  getCommentReplies,
  likeArticle,
  viewArticle,
} from '@/api'
import { ApiError } from '@/api/request'
import { useArticleStore, useAuthStore, useNotificationStore } from '@/stores'
import type { ArticleDetailDTO, CommentDTO, CommentReplyDTO } from '@/types'
import { ROUTES } from '@/constants/routes'
import { useAsyncAction } from '@/hooks/useAsyncAction'
import { useAsyncData } from '@/hooks/useAsyncData'
import { useTopLevelComments } from '@/hooks/useComments'
import { displayName, fileUrl, formatDateTime, fromNow } from '@/utils'

const { Title, Text, Paragraph } = Typography

/* ---------------- 评论 / 回复项（文件内组件） ---------------- */

/** 嵌套回复（CommentDTO）与扁平回复（CommentReplyDTO）的公共结构 */
type ReplyView = Pick<CommentReplyDTO, 'id' | 'content' | 'commenter' | 'replyToUser' | 'createdAt'>

function ReplyItem({ reply }: { reply: ReplyView }) {
  return (
    <div style={{ display: 'flex', gap: 8, padding: '6px 0' }}>
      <Avatar size={26} src={fileUrl(reply.commenter?.avatar)}>
        {displayName(reply.commenter?.displayName, reply.commenter?.username).slice(0, 1)}
      </Avatar>
      <div>
        <Space size={6} wrap>
          <Text strong>{displayName(reply.commenter?.displayName, reply.commenter?.username)}</Text>
          {reply.replyToUser && <Text type="secondary">回复 {displayName(reply.replyToUser.displayName, reply.replyToUser.username)}</Text>}
          <Text type="secondary" style={{ fontSize: 12 }}>{fromNow(reply.createdAt)}</Text>
        </Space>
        <div style={{ color: '#333' }}>{reply.content}</div>
      </div>
    </div>
  )
}

function CommentItem({
  comment,
  articleId,
  canManage,
  reload,
  onChanged,
}: {
  comment: CommentDTO
  articleId: number
  canManage: boolean
  reload: () => void
  onChanged?: () => void
}) {
  const user = useAuthStore((s) => s.user)
  const isAdmin = useAuthStore((s) => s.isAdmin)
  const [showEditor, setShowEditor] = useState(false)
  const [extraReplies, setExtraReplies] = useState<CommentReplyDTO[]>([])
  const [replyLoading, setReplyLoading] = useState(false)
  const [text, setText] = useState('')
  const { loading: sending, run: runReply } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '回复失败'),
  )
  const { run: runDelete } = useAsyncAction()

  const owner = comment.commenter?.id === user?.id
  const replies = comment.replies?.length ? comment.replies : []

  const loadMoreReplies = async () => {
    setReplyLoading(true)
    try {
      const res = await getCommentReplies(comment.id!, { size: 50 })
      setExtraReplies(res.content)
    } finally {
      setReplyLoading(false)
    }
  }

  const sendReply = async () => {
    if (!text.trim()) return
    const ok = await runReply(async () => {
      await createComment(articleId, { content: text.trim(), parentCommentId: comment.id })
      return true
    })
    if (!ok) return
    message.success('回复成功')
    setText('')
    setShowEditor(false)
    reload()
    onChanged?.()
  }

  return (
    <div style={{ display: 'flex', gap: 12, padding: '14px 0' }}>
      <Link to={ROUTES.user(comment.commenter?.publicId ?? '')}>
        <Avatar src={fileUrl(comment.commenter?.avatar)}>
          {displayName(comment.commenter?.displayName, comment.commenter?.username).slice(0, 1)}
        </Avatar>
      </Link>
      <div style={{ flex: 1 }}>
        <Space size={8} wrap>
          <Text strong>{displayName(comment.commenter?.displayName, comment.commenter?.username)}</Text>
          <Text type="secondary" style={{ fontSize: 12 }}>{fromNow(comment.createdAt)}</Text>
        </Space>
        <Paragraph style={{ margin: '4px 0 6px' }}>{comment.content}</Paragraph>
        <Space size={16}>
          <a onClick={() => setShowEditor((v) => !v)}>
            <CommentOutlined /> 回复
          </a>
          {(canManage || owner || isAdmin) && (
            <Popconfirm
              title="确认删除这条评论？"
              onConfirm={() =>
                runDelete(async () => {
                  await deleteComment(comment.id!)
                  message.success('已删除')
                  reload()
                  onChanged?.()
                  return true
                })
              }
            >
              <a style={{ color: '#ff4d4f' }}><DeleteOutlined /> 删除</a>
            </Popconfirm>
          )}
        </Space>

        {replies.map((r) => <ReplyItem key={r.id} reply={r} />)}
        {extraReplies.map((r) => <ReplyItem key={r.id} reply={r} />)}

        {(comment.replyCount ?? 0) > replies.length + extraReplies.length && (
          <Button type="link" size="small" loading={replyLoading} onClick={loadMoreReplies} style={{ padding: '4px 0' }}>
            展开全部 {comment.replyCount} 条回复
          </Button>
        )}

        {showEditor && (
          <Space.Compact style={{ width: '100%', marginTop: 8 }}>
            <Input.TextArea
              value={text}
              autoSize={{ minRows: 1, maxRows: 4 }}
              placeholder={`回复 ${displayName(comment.commenter?.displayName, comment.commenter?.username)}…`}
              onChange={(e) => setText(e.target.value)}
            />
            <Button type="primary" icon={<SendOutlined />} loading={sending} onClick={sendReply}>
              回复
            </Button>
          </Space.Compact>
        )}
      </div>
    </div>
  )
}

/* ---------------- 文章详情页 ---------------- */

export default function ArticleDetailPage() {
  const { id: articlePublicId } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const isLoggedIn = useAuthStore((s) => s.isLoggedIn)
  const user = useAuthStore((s) => s.user)
  const isAdmin = useAuthStore((s) => s.isAdmin)
  const isMobile = useIsMobile()
  const composerRef = useRef<HTMLDivElement | null>(null)
  const patchArticle = useArticleStore((s) => s.patchArticle)
  const refreshNotifications = useNotificationStore((s) => s.refresh)

  const [articlePatch, setArticlePatch] = useState<Partial<
    Pick<ArticleDetailDTO, 'isLiked' | 'likeCount' | 'commentCount'>
  > | null>(null)
  const [commentText, setCommentText] = useState('')

  const { data: loadedArticle, loading } = useAsyncData(
    () => (articlePublicId ? getArticleByPublicId(articlePublicId) : Promise.resolve(null)),
    [articlePublicId],
  )
  const article = loadedArticle ? { ...loadedArticle, ...(articlePatch ?? {}) } : null
  // 页内接口（评论/点赞/浏览）仍按自增 ID 调用，ID 来自公开标识解析出的详情
  const articleId = article?.id ?? 0

  const {
    data: comments,
    page: commentPage,
    setPage: setCommentPage,
    reload: reloadComments,
  } = useTopLevelComments(articleId, isLoggedIn && articleId > 0)

  const { loading: sending, run: runSendComment } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '评论失败'),
  )
  const { loading: liking, run: runLike } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '操作失败'),
  )

  // 切换文章时清空本地点赞补丁
  useEffect(() => {
    setArticlePatch(null)
  }, [articlePublicId])

  // 记录浏览（接口要求登录，失败静默）
  useEffect(() => {
    if (isLoggedIn && articleId > 0) viewArticle(articleId).catch(() => undefined)
  }, [articleId, isLoggedIn])

  const onLike = async () => {
    if (!isLoggedIn) {
      message.warning('请先登录后再点赞')
      navigate(ROUTES.login, { state: { from: ROUTES.article(articlePublicId ?? '') } })
      return
    }
    await runLike(async () => {
      await likeArticle(articleId)
      if (article) {
        const nextLiked = !article.isLiked
        const nextCount = (article.likeCount ?? 0) + (nextLiked ? 1 : -1)
        // 同步到全局 store，让列表卡片上的点赞数也能立即更新
        patchArticle(articleId, { isLiked: nextLiked, likeCount: nextCount })
        setArticlePatch({ isLiked: nextLiked, likeCount: nextCount })
      }
      // 点赞可能触发新通知，刷新一下
      refreshNotifications()
      return true
    })
  }

  const sendComment = async () => {
    if (!commentText.trim()) return
    const ok = await runSendComment(async () => {
      await createComment(articleId, { content: commentText.trim() })
      return true
    })
    if (!ok) return
    message.success('评论发表成功')
    setCommentText('')
    setCommentPage(0)
    reloadComments()
    void syncCommentCount()
  }

  /** 评论增删后回读最新评论数，同时同步到全局 store（首页/作者文章列表） */
  const syncCommentCount = async () => {
    if (!articlePublicId) return
    try {
      const fresh = await getArticleByPublicId(articlePublicId)
      if (fresh.commentCount == null) return
      setArticlePatch((prev) => ({ ...(prev ?? {}), commentCount: fresh.commentCount }))
      if (fresh.id != null) {
        patchArticle(fresh.id, { commentCount: fresh.commentCount })
      }
    } catch {
      // 计数同步失败不阻断评论操作
    }
  }

  /** 移动端底部“评论”：滚动到评论输入框并聚焦，未登录则引导登录 */
  const scrollToComposer = () => {
    if (!isLoggedIn) {
      navigate(ROUTES.login, { state: { from: ROUTES.article(articlePublicId ?? '') } })
      return
    }
    composerRef.current?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    window.setTimeout(() => {
      composerRef.current?.querySelector('textarea')?.focus()
    }, 300)
  }

  if (loading) {
    return <Card><Skeleton active paragraph={{ rows: 10 }} /></Card>
  }
  if (!article) {
    return <Card><Empty description="文章不存在或已被删除" /></Card>
  }

  const author = article.author
  const authorName = displayName(author?.displayName, author?.username)
  const sharePath = ROUTES.article(articlePublicId ?? '')

  const authorNode = author ? (
    isMobile ? (
      author.publicId ? (
        <Link
          to={ROUTES.user(author.publicId)}
          style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: '#595959' }}
        >
          <Avatar size={22} src={fileUrl(author.avatar)}>
            {authorName.slice(0, 1)}
          </Avatar>
          <Text>{authorName}</Text>
        </Link>
      ) : (
        <Space size={6}>
          <Avatar size={22} src={fileUrl(author.avatar)} />
          <Text>{authorName}</Text>
        </Space>
      )
    ) : (
      <Popover
        trigger="click"
        placement="bottomLeft"
        content={
          <div style={{ maxWidth: 280 }}>
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <Space size={12}>
                <Avatar size={48} src={fileUrl(author.avatar)}>
                  {authorName.slice(0, 1)}
                </Avatar>
                <div>
                  <Text strong style={{ fontSize: 16 }}>{authorName}</Text>
                  <br />
                  <Text type="secondary">@{author.username}</Text>
                </div>
              </Space>
              <Paragraph type="secondary" style={{ marginBottom: 0, fontSize: 13 }}>
                {author.bio || '这个人很神秘，什么都没有留下'}
              </Paragraph>
              <Link to={ROUTES.user(author.publicId ?? '')}>
                <Button size="small" type="primary" block>查看主页</Button>
              </Link>
            </Space>
          </div>
        }
      >
        <Space size={6} style={{ cursor: 'pointer' }}>
          <Avatar size={22} src={fileUrl(author.avatar)} />
          <Text>{authorName}</Text>
        </Space>
      </Popover>
    )
  ) : null

  return (
    <div className={isMobile ? 'mobile-article-page' : undefined}>
      <Card style={{ marginBottom: 16 }}>
        <Title
          level={2}
          className={isMobile ? 'mobile-article-title' : undefined}
          style={isMobile ? { marginTop: 0, marginBottom: 12, fontSize: 22, lineHeight: 1.4 } : { marginBottom: 12 }}
        >
          {article.title}
        </Title>
        <Space
          size={12}
          wrap
          className={isMobile ? 'mobile-article-meta' : undefined}
          style={{ color: '#999', marginBottom: 16 }}
        >
          {authorNode}
          <span>发布于 {formatDateTime(article.createdAt)}</span>
          {article.categories?.map((c) => (
            <Tag key={c.id} color="orange" style={{ marginInlineEnd: 0 }}>{c.name}</Tag>
          ))}
          {article.tags?.map((t) => (
            <Tag key={t} color="blue" style={{ marginInlineEnd: 0 }}>{t}</Tag>
          ))}
        </Space>

        {article.coverImage && (
          <img
            src={fileUrl(article.coverImage)}
            alt={article.title ?? 'cover'}
            className={isMobile ? 'mobile-article-cover' : undefined}
            style={
              isMobile
                ? undefined
                : { width: '100%', maxHeight: 360, objectFit: 'cover', borderRadius: 8, marginBottom: 20 }
            }
          />
        )}

        <MarkdownView content={article.content} />

        {!isMobile && (
          <>
            <Divider />
            <Space size={24} style={{ justifyContent: 'center', width: '100%', fontSize: 16 }}>
              <Button
                size="large"
                shape="round"
                loading={liking}
                type={article.isLiked ? 'primary' : 'default'}
                danger={article.isLiked}
                icon={article.isLiked ? <LikeFilled /> : <LikeOutlined />}
                onClick={onLike}
              >
                {article.likeCount ?? 0}
              </Button>
              <span style={{ color: '#999' }}><CommentOutlined /> {article.commentCount ?? 0}</span>
              <span style={{ color: '#999' }}><StarOutlined /> {article.favoriteCount ?? 0}</span>
            </Space>
          </>
        )}
      </Card>

      <Card title={`评论 ${article.commentCount ?? ''}`}>
        {!isLoggedIn ? (
          <Alert
            type="warning"
            showIcon
            message="登录后即可查看和发表评论"
            action={<Button type="primary" size="small" onClick={() => navigate(ROUTES.login, { state: { from: sharePath } })}>去登录</Button>}
          />
        ) : (
          <>
            <div ref={composerRef} className={isMobile ? 'mobile-comment-composer' : undefined}>
              <Space.Compact style={{ width: '100%' }}>
                <Input.TextArea
                  value={commentText}
                  autoSize={{ minRows: 2, maxRows: 6 }}
                  placeholder={`${user?.displayName || user?.username || '我'}，说点什么吧…（1-500 字）`}
                  maxLength={500}
                  showCount
                  onChange={(e) => setCommentText(e.target.value)}
                />
              </Space.Compact>
              <div style={{ textAlign: isMobile ? 'left' : 'right', marginTop: 8 }}>
                <Button
                  type="primary"
                  icon={<SendOutlined />}
                  loading={sending}
                  onClick={sendComment}
                  block={isMobile}
                >
                  发表评论
                </Button>
              </div>
            </div>
            <Divider style={{ margin: '12px 0' }} />
            {comments && comments.content.length > 0 ? (
              <>
                {comments.content.map((c) => (
                  <CommentItem key={c.id} comment={c} articleId={articleId} canManage={isAdmin} reload={reloadComments} onChanged={syncCommentCount} />
                ))}
                {comments.totalPages > 1 && (
                  <Pagination
                    style={{ marginTop: 12, textAlign: 'center' }}
                    simple={isMobile}
                    current={commentPage + 1}
                    pageSize={comments.size}
                    total={comments.totalElements}
                    showSizeChanger={false}
                    onChange={(p) => setCommentPage(p - 1)}
                  />
                )}
              </>
            ) : (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有评论，快来抢沙发" />
            )}
          </>
        )}
      </Card>

      {isMobile && (
        <div className="mobile-actionbar" role="group" aria-label="文章操作">
          <button
            type="button"
            className={`mobile-actionbar__btn${article.isLiked ? ' is-active' : ''}`}
            onClick={() => void onLike()}
            disabled={liking}
            aria-pressed={Boolean(article.isLiked)}
            aria-label={article.isLiked ? '取消点赞' : '点赞'}
          >
            {article.isLiked ? <LikeFilled /> : <LikeOutlined />}
            <span>{article.likeCount ?? 0}</span>
          </button>
          <button
            type="button"
            className="mobile-actionbar__btn"
            onClick={scrollToComposer}
            aria-label="评论"
          >
            <CommentOutlined />
            <span>{article.commentCount ?? 0}</span>
          </button>
          <ShareButton title={article.title} url={sharePath} className="mobile-actionbar__btn">
            <ShareAltOutlined />
            <span>分享</span>
          </ShareButton>
        </div>
      )}
    </div>
  )
}
