/**
 * 通知中心（移动端底部 Tab 独立页面，替换桌面端的 Popover 弹层）。
 * - 分页加载 + 加载更多
 * - 单条已读 / 全部已读 / 删除
 * - 点击通知按类型跳转到文章、用户主页或私信
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { Avatar, Button, Card, Empty, Popconfirm, Skeleton, Space, Typography, message } from 'antd'
import { CheckOutlined, DeleteOutlined, ReloadOutlined } from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import { deleteNotification, listNotifications } from '@/api'
import { ApiError } from '@/api/request'
import { useNotificationStore } from '@/stores'
import type { NotificationDTO } from '@/types'
import { NOTIFICATION_TYPE_ICON, notificationTarget } from '@/constants/notifications'
import { fileUrl, fromNow } from '@/utils'

const { Text } = Typography
const PAGE_SIZE = 20

export default function NotificationsPage() {
  const navigate = useNavigate()
  const counts = useNotificationStore((s) => s.counts)
  const fetchCounts = useNotificationStore((s) => s.fetchCounts)
  const fetchList = useNotificationStore((s) => s.fetchList)
  const markAllRead = useNotificationStore((s) => s.markAllRead)
  const markOneRead = useNotificationStore((s) => s.markOneRead)

  const [items, setItems] = useState<NotificationDTO[]>([])
  const [loading, setLoading] = useState(true)
  const [loadingMore, setLoadingMore] = useState(false)
  const [marking, setMarking] = useState(false)
  const [error, setError] = useState<unknown>(null)
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)

  const seqRef = useRef(0)
  const busyRef = useRef(false)

  const loadFirstPage = useCallback(async () => {
    const seq = ++seqRef.current
    busyRef.current = true
    setLoading(true)
    setError(null)
    try {
      const res = await listNotifications({ page: 0, size: PAGE_SIZE })
      if (seq !== seqRef.current) return
      const content = res.content ?? []
      setItems(content)
      setPage(0)
      setHasMore((res.totalPages ?? 1) > 1 && content.length > 0)
    } catch (err) {
      if (seq === seqRef.current) setError(err)
    } finally {
      if (seq === seqRef.current) {
        setLoading(false)
        busyRef.current = false
      }
    }
  }, [])

  useEffect(() => {
    void loadFirstPage()
    void fetchCounts(true)
  }, [loadFirstPage, fetchCounts])

  const loadMore = async () => {
    if (busyRef.current || !hasMore) return
    const seq = seqRef.current
    const nextPage = page + 1
    busyRef.current = true
    setLoadingMore(true)
    try {
      const res = await listNotifications({ page: nextPage, size: PAGE_SIZE })
      if (seq !== seqRef.current) return
      const content = res.content ?? []
      setItems((prev) => {
        const seen = new Set(prev.map((n) => n.id))
        return [...prev, ...content.filter((n) => !seen.has(n.id))]
      })
      setPage(nextPage)
      setHasMore(nextPage + 1 < (res.totalPages ?? 1) && content.length > 0)
    } catch (err) {
      if (seq === seqRef.current) message.error(err instanceof ApiError ? err.message : '加载失败，请重试')
    } finally {
      if (seq === seqRef.current) {
        setLoadingMore(false)
        busyRef.current = false
      }
    }
  }

  const handleMarkAll = async () => {
    if (marking || counts.unread === 0) return
    setMarking(true)
    try {
      await markAllRead()
      setItems((prev) => prev.map((n) => ({ ...n, isRead: true })))
      message.success('已全部标记为已读')
    } catch {
      message.error('操作失败，请重试')
    } finally {
      setMarking(false)
    }
  }

  const handleItemClick = (n: NotificationDTO) => {
    if (!n.isRead && n.id) {
      void markOneRead(n.id)
      setItems((prev) => prev.map((item) => (item.id === n.id ? { ...item, isRead: true } : item)))
    }
    const target = notificationTarget(n)
    if (target) navigate(target)
  }

  const handleDelete = async (n: NotificationDTO) => {
    if (!n.id) return
    try {
      await deleteNotification(n.id)
      setItems((prev) => prev.filter((item) => item.id !== n.id))
      message.success('已删除')
      void fetchCounts(true)
      void fetchList()
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '删除失败，请重试')
    }
  }

  return (
    <div style={{ maxWidth: 720, margin: '0 auto' }}>
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 8,
          marginBottom: 12,
        }}
      >
        <Text type="secondary" style={{ fontSize: 13 }}>
          未读 {counts.unread} 条{counts.total ? ` · 共 ${counts.total} 条` : ''}
        </Text>
        <Space size={4}>
          <Button
            size="small"
            type="text"
            icon={<ReloadOutlined />}
            onClick={() => {
              void loadFirstPage()
              void fetchCounts(true)
            }}
          >
            刷新
          </Button>
          <Button
            size="small"
            type="text"
            icon={<CheckOutlined />}
            disabled={counts.unread === 0 || marking}
            loading={marking}
            onClick={() => void handleMarkAll()}
          >
            全部已读
          </Button>
        </Space>
      </div>

      <Card styles={{ body: { padding: '4px 16px' } }}>
        {loading ? (
          <Skeleton active avatar paragraph={{ rows: 4 }} style={{ padding: '12px 0' }} />
        ) : error && items.length === 0 ? (
          <div className="mobile-empty">
            <p className="mobile-empty__title">加载失败</p>
            <p className="mobile-empty__desc">网络似乎不太稳定，请稍后重试</p>
            <Button type="primary" onClick={() => void loadFirstPage()}>
              重新加载
            </Button>
          </div>
        ) : items.length === 0 ? (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无通知" style={{ padding: '24px 0' }} />
        ) : (
          <>
            {items.map((n) => (
              <div
                key={n.id}
                className={`mobile-notification-item${n.isRead ? '' : ' is-unread'}`}
                role="button"
                tabIndex={0}
                onClick={() => handleItemClick(n)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault()
                    handleItemClick(n)
                  }
                }}
              >
                <Avatar
                  size={40}
                  src={n.sender ? fileUrl(n.sender.avatar) : undefined}
                  style={{ backgroundColor: n.sender ? '#fa541c' : '#878787', flex: '0 0 auto' }}
                >
                  {n.sender
                    ? (n.sender.displayName ?? n.sender.username ?? '?').slice(0, 1)
                    : NOTIFICATION_TYPE_ICON[n.type ?? 'SYSTEM'] ?? '🔔'}
                </Avatar>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span style={{ fontSize: 14, fontWeight: 600 }}>
                      {NOTIFICATION_TYPE_ICON[n.type ?? ''] ?? '🔔'} {n.title ?? '通知'}
                    </span>
                    {!n.isRead && (
                      <span
                        aria-label="未读"
                        style={{
                          display: 'inline-block',
                          width: 6,
                          height: 6,
                          borderRadius: '50%',
                          background: '#fa541c',
                        }}
                      />
                    )}
                  </div>
                  <div
                    style={{
                      marginTop: 4,
                      color: '#595959',
                      fontSize: 13,
                      lineHeight: 1.6,
                      overflow: 'hidden',
                      display: '-webkit-box',
                      WebkitLineClamp: 2,
                      WebkitBoxOrient: 'vertical',
                      wordBreak: 'break-word',
                    }}
                  >
                    {n.content}
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 4 }}>
                    <span style={{ color: '#8c8c8c', fontSize: 12 }}>{fromNow(n.createdAt)}</span>
                    <span onClick={(event) => event.stopPropagation()}>
                      <Popconfirm
                        title="删除这条通知？"
                        okText="删除"
                        cancelText="取消"
                        onConfirm={() => void handleDelete(n)}
                      >
                        <Button
                          type="text"
                          size="small"
                          danger
                          icon={<DeleteOutlined />}
                          aria-label="删除通知"
                        />
                      </Popconfirm>
                    </span>
                  </div>
                </div>
              </div>
            ))}
            <div style={{ textAlign: 'center', padding: '12px 0' }}>
              {hasMore ? (
                <Button type="link" loading={loadingMore} onClick={() => void loadMore()}>
                  {loadingMore ? '加载中…' : '加载更多'}
                </Button>
              ) : (
                <Text type="secondary" style={{ fontSize: 12 }}>
                  {items.length > 2 ? '没有更多通知了' : ''}
                </Text>
              )}
            </div>
          </>
        )}
      </Card>
    </div>
  )
}
