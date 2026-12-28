/**
 * 私信页面（/messages 与 /messages/:publicId）。
 *
 * - 从其他用户主页点击「私信」会以新窗口打开 /messages/:publicId
 * - 实时消息只保存在服务端内存，页面轮询获取
 * - 只有用户点击「同步私信记录」并在确认框中同意后，会话快照才写入数据库
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import {
  Alert,
  Avatar,
  Button,
  Card,
  Col,
  Empty,
  Input,
  List,
  Modal,
  Popconfirm,
  Row,
  Skeleton,
  Space,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd'
import { MessageOutlined, SyncOutlined } from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import {
  getConversation,
  getConversations,
  getSyncedConversation,
  getSyncedConversations,
  getUserProfileByPublicId,
  sendPrivateMessage,
  syncPrivateMessages,
} from '@/api'
import { ApiError } from '@/api/request'
import { ROUTES } from '@/constants/routes'
import { useIsMobile } from '@/hooks/useBreakpoint'
import type {
  ConversationDTO,
  ConversationSummaryDTO,
  PrivateMessageDTO,
  SyncedConversationDTO,
  UserProfileDTO,
} from '@/types'
import { displayName, fileUrl, formatDateTime, truncate } from '@/utils'

const { Text } = Typography

function MessageBubble({ item }: { item: PrivateMessageDTO }) {
  return (
    <div style={{ display: 'flex', justifyContent: item.mine ? 'flex-end' : 'flex-start', marginBottom: 10 }}>
      <div
        style={{
          maxWidth: '72%',
          padding: '8px 12px',
          borderRadius: 10,
          background: item.mine ? '#fa541c' : '#ffffff',
          color: item.mine ? '#ffffff' : '#333333',
          boxShadow: '0 1px 2px rgba(0,0,0,0.06)',
        }}
      >
        {!item.mine && (
          <div style={{ fontSize: 12, opacity: 0.65, marginBottom: 2 }}>
            {item.senderName || '对方'}
          </div>
        )}
        <div style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>{item.content}</div>
        <div style={{ fontSize: 11, opacity: 0.65, marginTop: 4, textAlign: 'right' }}>
          {formatDateTime(item.sentAt)}
        </div>
      </div>
    </div>
  )
}

export default function MessagesPage() {
  const { publicId: peerPublicId } = useParams<{ publicId: string }>()
  const navigate = useNavigate()
  const isMobile = useIsMobile()
  const messageScrollRef = useRef<HTMLDivElement | null>(null)

  const [peer, setPeer] = useState<UserProfileDTO | null>(null)
  const [peerLoading, setPeerLoading] = useState(Boolean(peerPublicId))
  const [peerError, setPeerError] = useState<string | null>(null)

  const [conversation, setConversation] = useState<ConversationDTO | null>(null)
  const [conversations, setConversations] = useState<ConversationSummaryDTO[]>([])
  const [syncedRecords, setSyncedRecords] = useState<SyncedConversationDTO[]>([])
  const [content, setContent] = useState('')
  const [sending, setSending] = useState(false)
  const [syncing, setSyncing] = useState(false)

  const [syncedOpen, setSyncedOpen] = useState(false)
  const [syncedDetail, setSyncedDetail] = useState<SyncedConversationDTO | null>(null)

  // 解析地址栏中的 publicId
  useEffect(() => {
    let active = true
    if (!peerPublicId) {
      setPeer(null)
      setPeerError(null)
      setPeerLoading(false)
      return
    }
    setPeerLoading(true)
    setPeerError(null)
    getUserProfileByPublicId(peerPublicId)
      .then((profile) => {
        if (active) setPeer(profile)
      })
      .catch((err) => {
        if (!active) return
        setPeer(null)
        setPeerError(err instanceof ApiError ? err.message : '用户不存在')
      })
      .finally(() => {
        if (active) setPeerLoading(false)
      })
    return () => {
      active = false
    }
  }, [peerPublicId])

  // 轮询当前会话（实时消息不落库，只能从内存读取）
  useEffect(() => {
    if (!peer?.id) {
      setConversation(null)
      return
    }
    let active = true
    const load = async () => {
      try {
        const data = await getConversation(peer.id!)
        if (active) setConversation(data)
      } catch {
        // 轮询失败保持上一次状态，避免页面抖动
      }
    }
    void load()
    const timer = window.setInterval(load, 4000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [peer?.id])

  const loadLists = useCallback(async () => {
    try {
      const [activeList, syncedList] = await Promise.all([getConversations(), getSyncedConversations()])
      setConversations(activeList)
      setSyncedRecords(syncedList)
    } catch {
      // 列表轮询失败静默处理
    }
  }, [])

  useEffect(() => {
    void loadLists()
    const timer = window.setInterval(loadLists, 8000)
    return () => window.clearInterval(timer)
  }, [loadLists])

  // 新消息到达后只滚动会话容器，避免把整页带走
  const messageCount = conversation?.messages?.length ?? 0
  useEffect(() => {
    const el = messageScrollRef.current
    if (!el) return
    el.scrollTop = el.scrollHeight
  }, [messageCount])

  const openChat = (publicId?: string) => {
    if (!publicId) return
    navigate(ROUTES.message(publicId))
  }

  const send = async () => {
    const text = content.trim()
    if (!text || !peer?.id) return
    setSending(true)
    try {
      await sendPrivateMessage(peer.id, text)
      setContent('')
      setConversation(await getConversation(peer.id))
      await loadLists()
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '发送失败')
    } finally {
      setSending(false)
    }
  }

  const sync = async () => {
    if (!peer?.id) return
    setSyncing(true)
    try {
      const record = await syncPrivateMessages(peer.id)
      message.success(`已同步 ${record.messageCount} 条私信记录，仅你本人可见`)
      await loadLists()
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '同步失败')
    } finally {
      setSyncing(false)
    }
  }

  const openSynced = async (record: SyncedConversationDTO) => {
    setSyncedOpen(true)
    setSyncedDetail(null)
    try {
      setSyncedDetail(await getSyncedConversation(record.peerId))
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '读取同步记录失败')
      setSyncedOpen(false)
    }
  }

  const renderSidebar = () => (
    <Card styles={{ body: { paddingTop: 0 } }}>
      <Tabs
        items={[
          {
            key: 'active',
            label: `会话${conversations.length ? ` (${conversations.length})` : ''}`,
            children: (
              <List
                dataSource={conversations}
                locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无进行中的会话" /> }}
                renderItem={(item) => (
                  <List.Item
                    style={{ cursor: 'pointer' }}
                    onClick={() => openChat(item.peerPublicId)}
                  >
                    <List.Item.Meta
                      avatar={
                        <Avatar src={fileUrl(item.peerAvatar)} style={{ backgroundColor: '#fa541c' }}>
                          {displayName(item.peerDisplayName, item.peerUsername).slice(0, 1)}
                        </Avatar>
                      }
                      title={
                        <Space size={6}>
                          <span>{displayName(item.peerDisplayName, item.peerUsername)}</span>
                          {!item.connected && <Tag color="default">未互关</Tag>}
                        </Space>
                      }
                      description={
                        <Text type="secondary" style={{ fontSize: 12 }}>
                          {truncate(item.lastMessage, 18)} · {formatDateTime(item.lastMessageAt)}
                        </Text>
                      }
                    />
                  </List.Item>
                )}
              />
            ),
          },
          {
            key: 'synced',
            label: `已同步${syncedRecords.length ? ` (${syncedRecords.length})` : ''}`,
            children: (
              <List
                dataSource={syncedRecords}
                locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有同步过私信记录" /> }}
                renderItem={(item) => (
                  <List.Item style={{ cursor: 'pointer' }} onClick={() => void openSynced(item)}>
                    <List.Item.Meta
                      avatar={
                        <Avatar src={fileUrl(item.peerAvatar)} style={{ backgroundColor: '#fa541c' }}>
                          {displayName(item.peerDisplayName, item.peerUsername).slice(0, 1)}
                        </Avatar>
                      }
                      title={displayName(item.peerDisplayName, item.peerUsername)}
                      description={
                        <Text type="secondary" style={{ fontSize: 12 }}>
                          {item.messageCount} 条 · 同步于 {formatDateTime(item.syncedAt)}
                        </Text>
                      }
                    />
                  </List.Item>
                )}
              />
            ),
          },
        ]}
      />
    </Card>
  )

  const renderChat = () => {
    if (!peerPublicId) {
      return (
        <Card>
          <Empty
            description={
              isMobile
                ? '从会话列表选择联系人，或在用户主页点击「私信」发起聊天'
                : '从左侧选择会话，或从用户主页点击「私信」发起聊天'
            }
          />
        </Card>
      )
    }
    if (peerLoading) {
      return <Card><Skeleton active /></Card>
    }
    if (peerError || !peer) {
      return <Card><Empty description={peerError || '用户不存在'} /></Card>
    }

    const messages = conversation?.messages ?? []
    const canSend = conversation?.canSend ?? false
    const connected = conversation?.connected ?? false
    const peerReplied = messages.some((item) => !item.mine)

    return (
      <Card
        title={
          <Space size={8} wrap>
            <Avatar src={fileUrl(peer.avatar)} style={{ backgroundColor: '#fa541c' }}>
              {displayName(peer.displayName, peer.username).slice(0, 1)}
            </Avatar>
            <span>{displayName(peer.displayName, peer.username)}</span>
            {!isMobile && (
              <Tag color={connected ? 'green' : 'default'}>{connected ? '已建立关注关系' : '未互相关注'}</Tag>
            )}
          </Space>
        }
        extra={
          <Button
            icon={<MessageOutlined />}
            aria-label="查看主页"
            onClick={() => navigate(ROUTES.user(peer.publicId ?? ''))}
          >
            {isMobile ? null : '查看主页'}
          </Button>
        }
      >
        {!conversation ? (
          <Skeleton active />
        ) : (
          <>
            <div
              ref={messageScrollRef}
              className={isMobile ? 'mobile-message-scroll' : undefined}
              style={
                isMobile
                  ? undefined
                  : { height: 380, overflowY: 'auto', background: '#fafafa', borderRadius: 8, padding: 12 }
              }
            >
              {messages.length > 0 ? (
                messages.map((item) => <MessageBubble key={item.id} item={item} />)
              ) : (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description="还没有消息，打个招呼吧"
                  style={{ marginTop: isMobile ? 48 : 96 }}
                />
              )}
            </div>

            {!connected && !peerReplied && (
              <Alert
                style={{ marginTop: 12 }}
                type={canSend ? 'info' : 'warning'}
                showIcon
                message={
                  canSend
                    ? '你们尚未互相关注：在对方回复前，你只能发送 1 条消息。'
                    : '已发送 1 条消息，等待对方回复后才能继续发送。'
                }
              />
            )}

            <div className={isMobile ? 'mobile-message-composer' : undefined} style={{ marginTop: 12 }}>
              <Input.TextArea
                value={content}
                onChange={(e) => setContent(e.target.value)}
                rows={isMobile ? 2 : 3}
                maxLength={1000}
                showCount
                disabled={!canSend || sending}
                placeholder={canSend ? '输入私信内容…' : '等待对方回复后可继续发送'}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
                    e.preventDefault()
                    void send()
                  }
                }}
              />
              <div
                style={{
                  display: 'flex',
                  flexDirection: isMobile ? 'column' : 'row',
                  justifyContent: 'space-between',
                  alignItems: isMobile ? 'stretch' : 'center',
                  gap: 8,
                  marginTop: 8,
                }}
              >
                <Text type="secondary" style={{ fontSize: 12 }}>
                  私信默认仅保存在本次会话中；只有点击「同步私信记录」并确认后才会写入数据库。
                </Text>
                <Space wrap>
                  <Popconfirm
                    title="同步私信记录"
                    description="确认后会把当前会话内容保存到服务器数据库，仅你本人可见；不点击则不会存储任何私信内容。"
                    okText="同意并同步"
                    cancelText="取消"
                    onConfirm={() => void sync()}
                    disabled={messages.length === 0}
                  >
                    <Button
                      icon={<SyncOutlined />}
                      loading={syncing}
                      disabled={messages.length === 0}
                    >
                      同步私信记录
                    </Button>
                  </Popconfirm>
                  <Button type="primary" loading={sending} disabled={!canSend || !content.trim()} onClick={() => void send()}>
                    发送
                  </Button>
                </Space>
              </div>
            </div>
          </>
        )}
      </Card>
    )
  }

  return (
    <>
      {isMobile ? (
        peerPublicId ? (
          renderChat()
        ) : (
          renderSidebar()
        )
      ) : (
        <Row gutter={24}>
          <Col xs={24} md={9}>{renderSidebar()}</Col>
          <Col xs={24} md={15}>{renderChat()}</Col>
        </Row>
      )}

      <Modal
        open={syncedOpen}
        onCancel={() => setSyncedOpen(false)}
        footer={null}
        width={560}
        title={
          syncedDetail
            ? `与 ${displayName(syncedDetail.peerDisplayName, syncedDetail.peerUsername)} 的同步记录`
            : '同步记录'
        }
      >
        {!syncedDetail ? (
          <Skeleton active />
        ) : (
          <>
            <Text type="secondary" style={{ fontSize: 12 }}>
              同步于 {formatDateTime(syncedDetail.syncedAt)} · 共 {syncedDetail.messageCount} 条 · 仅本人可见
            </Text>
            <div
              className={isMobile ? 'mobile-message-scroll' : undefined}
              style={
                isMobile
                  ? { marginTop: 12 }
                  : {
                      height: 360,
                      overflowY: 'auto',
                      background: '#fafafa',
                      borderRadius: 8,
                      padding: 12,
                      marginTop: 12,
                    }
              }
            >
              {(syncedDetail.messages ?? []).map((item) => (
                <MessageBubble key={item.id} item={item} />
              ))}
            </div>
          </>
        )}
      </Modal>
    </>
  )
}
