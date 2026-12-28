/**
 * 个人中心 / 用户主页（同一页面按路由区分）：
 * - /profile      当前用户：资料编辑、头像上传、修改密码、我的文章、收藏夹
 * - /u/:userId    公开主页：用户卡片 + TA 的已发布文章列表
 */
import { useEffect, useState } from 'react'
import {
  Avatar,
  Button,
  Card,
  Col,
  Descriptions,
  Empty,
  Form,
  Input,
  List,
  Pagination,
  Popconfirm,
  Row,
  Skeleton,
  Space,
  Tabs,
  Tag,
  Typography,
  Upload,
  message,
} from 'antd'
import type { UploadProps } from 'antd'
import {
  DeleteOutlined,
  EditOutlined,
  FolderOpenOutlined,
  LogoutOutlined,
  MessageOutlined,
  PlusOutlined,
  SendOutlined,
  UploadOutlined,
  UserAddOutlined,
  UserDeleteOutlined,
} from '@ant-design/icons'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import ArticleCard from '@/components/ArticleCard'
import MobileArticleCard from '@/components/mobile/MobileArticleCard'
import {
  archiveArticle,
  changeMyPassword,
  deleteArticle,
  followUser,
  getArticlesByAuthor,
  getFollowers,
  getFollowing,
  getFollowStatus,
  getUserProfileByPublicId,
  publishArticle,
  unfollowUser,
  updateMyInfo,
  uploadFile,
} from '@/api'
import { ApiError } from '@/api/request'
import { useAuthStore, useArticleStore } from '@/stores'
import type {
  ArticleListItemDTO,
  FollowStatusDTO,
  FollowUserDTO,
  UserPasswordChangeRequest,
  UserUpdateRequest,
} from '@/types'
import { ROUTES } from '@/constants/routes'
import { ARTICLE_STATUS_META } from '@/constants/status'
import { NEW_PASSWORD_RULES, PASSWORD_PLACEHOLDER } from '@/constants/validation'
import { useAsyncAction } from '@/hooks/useAsyncAction'
import { useAsyncData } from '@/hooks/useAsyncData'
import { usePagedRequest } from '@/hooks/usePagedRequest'
import { useAuthorArticles } from '@/hooks/useArticles'
import { useMyCategories } from '@/hooks/useMyCategories'
import { useIsMobile } from '@/hooks/useBreakpoint'
import { compressImage } from '@/lib/image'
import { displayName, fileUrl, formatDate, formatDateTime } from '@/utils'

/** customRequest 入参类型，直接从 antd 推导，避免依赖 rc-upload 内部路径 */
type UploadRequestOption = Parameters<NonNullable<UploadProps['customRequest']>>[0]

const { Title, Paragraph, Text } = Typography

/* ---------------- 公开用户主页 ---------------- */

function PublicProfile({ publicId }: { publicId: string }) {
  const navigate = useNavigate()
  const location = useLocation()
  const isMobile = useIsMobile()
  const me = useAuthStore((s) => s.user)
  const [page, setPage] = useState(0)

  // 先用公开标识取用户资料，再用其中的自增 ID 查文章列表（文章接口仍按 ID 调用）
  const { data, loading } = useAsyncData(
    async () => {
      const profile = await getUserProfileByPublicId(publicId)
      const articles = await getArticlesByAuthor(profile.id!, {
        page,
        size: 8,
        sortBy: 'createdAt',
        sortDirection: 'desc',
      })
      return [profile, articles] as const
    },
    [publicId, page],
  )
  const profile = data?.[0] ?? null
  const articles = data?.[1] ?? null

  const [followStatus, setFollowStatus] = useState<FollowStatusDTO | null>(null)
  const [followLoading, setFollowLoading] = useState(false)

  useEffect(() => {
    let active = true
    if (!profile?.id) {
      setFollowStatus(null)
      return
    }
    getFollowStatus(profile.id)
      .then((status) => {
        if (active) setFollowStatus(status)
      })
      .catch(() => {
        // 未登录或网络异常时保持默认展示
      })
    return () => {
      active = false
    }
  }, [profile?.id])

  const toggleFollow = async () => {
    if (!me) {
      message.info('登录后才能关注')
      navigate(ROUTES.login, { state: { from: location.pathname } })
      return
    }
    if (!profile?.id) return
    setFollowLoading(true)
    try {
      const status = followStatus?.following
        ? await unfollowUser(profile.id)
        : await followUser(profile.id)
      setFollowStatus(status)
      message.success(status.following ? '已关注' : '已取消关注')
    } catch (err) {
      message.error(err instanceof ApiError ? err.message : '操作失败')
    } finally {
      setFollowLoading(false)
    }
  }

  const openChat = () => {
    if (!me) {
      message.info('登录后才能私信')
      navigate(ROUTES.login, { state: { from: location.pathname } })
      return
    }
    if (!profile?.publicId) return
    const target = ROUTES.message(profile.publicId)
    // 移动端留在当前标签页，避免浏览器拦截/多标签切换
    if (isMobile) navigate(target)
    else window.open(target, '_blank', 'noopener,noreferrer')
  }

  if (loading) return <Skeleton active />
  if (!profile) return <Card><Empty description="用户不存在" /></Card>

  const isSelf = me?.id === profile.id
  const followerCount = followStatus?.followerCount ?? profile.followerCount ?? 0
  const followingCount = followStatus?.followingCount ?? profile.followingCount ?? 0

  return (
    <Row gutter={24}>
      <Col xs={24} md={7}>
        <Card style={{ textAlign: 'center' }}>
          <Avatar size={96} src={fileUrl(profile.avatar)} style={{ backgroundColor: '#fa541c' }}>
            {displayName(profile.displayName, profile.username).slice(0, 1)}
          </Avatar>
          <Title level={4} style={{ margin: '12px 0 4px' }}>
            {displayName(profile.displayName, profile.username)}
          </Title>
          <Text type="secondary">@{profile.username}</Text>
          <Paragraph type="secondary" style={{ marginTop: 12 }}>{profile.bio || '这个人很神秘，什么都没有留下'}</Paragraph>
          <Space size={24} style={{ justifyContent: 'center' }}>
            <div><Text strong>{profile.articleCount ?? 0}</Text><br /><Text type="secondary">文章</Text></div>
            <div><Text strong>{profile.commentCount ?? 0}</Text><br /><Text type="secondary">评论</Text></div>
            <div><Text strong>{followingCount}</Text><br /><Text type="secondary">关注</Text></div>
            <div><Text strong>{followerCount}</Text><br /><Text type="secondary">粉丝</Text></div>
          </Space>
          <Paragraph type="secondary" style={{ marginTop: 12, marginBottom: 0, fontSize: 12 }}>
            加入于 {formatDate(profile.createdAt)}
          </Paragraph>
          <Space style={{ marginTop: 16 }} wrap className="mobile-profile-actions">
            {isSelf ? (
              <Button onClick={() => navigate(ROUTES.profile)}>编辑我的资料</Button>
            ) : (
              <>
                <Button
                  type={followStatus?.following ? 'default' : 'primary'}
                  icon={followStatus?.following ? <UserDeleteOutlined /> : <UserAddOutlined />}
                  loading={followLoading}
                  onClick={() => void toggleFollow()}
                >
                  {followStatus?.following ? '取消关注' : '关注'}
                </Button>
                <Button icon={<MessageOutlined />} onClick={openChat}>私信</Button>
              </>
            )}
          </Space>
        </Card>
      </Col>
      <Col xs={24} md={17}>
        <Title level={5}>TA 的文章</Title>
        {articles?.content.length ? (
          <>
            {articles.content.map((a) =>
              isMobile ? (
                <MobileArticleCard key={a.id} article={a} />
              ) : (
                <ArticleCard key={a.id} article={a} />
              ),
            )}
            <div style={{ textAlign: 'center' }}>
              <Pagination
              current={page + 1}
              pageSize={articles.size}
              total={articles.totalElements}
              showSizeChanger={false}
              simple={isMobile}
              onChange={(p) => setPage(p - 1)}
            />
            </div>
          </>
        ) : (
          <Card><Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂时没有发布文章" /></Card>
        )}
      </Col>
    </Row>
  )
}

/* ---------------- 当前用户个人中心 ---------------- */

function MyProfile() {
  const user = useAuthStore((s) => s.user)
  const setUser = useAuthStore((s) => s.setUser)
  const refreshUser = useAuthStore((s) => s.refreshUser)
  const logout = useAuthStore((s) => s.logout)
  const navigate = useNavigate()
  const isMobile = useIsMobile()
  const [profileForm] = Form.useForm<UserUpdateRequest>()
  const [pwdForm] = Form.useForm<UserPasswordChangeRequest>()

  const { data: followStatus } = useAsyncData(
    async () => (user?.id ? getFollowStatus(user.id) : null),
    [user?.id],
  )

  useEffect(() => {
    if (user) profileForm.setFieldsValue({ displayName: user.displayName ?? '', bio: user.bio ?? '', avatar: user.avatar ?? '' })
  }, [user, profileForm])

  const { loading: savingProfile, run: runSaveProfile } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '保存失败'),
  )
  const { loading: savingPwd, run: runChangePassword } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '修改失败'),
  )
  const { loading: uploading, run: runUpload } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '上传失败'),
  )

  const customUpload = async (option: UploadRequestOption) => {
    const original = option.file as File
    // 头像不需要原图分辨率，移动端上传前压缩到 1024px 以内
    const res = await runUpload(async () => uploadFile(await compressImage(original, { maxEdge: 1024 })))
    if (!res) return
    profileForm.setFieldValue('avatar', res.fileUrl ?? res.fileName ?? '')
    setUser(user ? { ...user, avatar: res.fileUrl ?? res.fileName } : user)
    message.success('头像上传成功，保存资料后生效')
  }

  const saveProfile = async (values: UserUpdateRequest) => {
    const ok = await runSaveProfile(async () => {
      await updateMyInfo(values)
      await refreshUser()
      return true
    })
    if (ok) message.success('资料已更新')
  }

  const changePassword = async (values: UserPasswordChangeRequest) => {
    const ok = await runChangePassword(async () => {
      await changeMyPassword(values)
      return true
    })
    if (ok) {
      message.success('密码修改成功')
      pwdForm.resetFields()
    }
  }

  if (!user) return <Skeleton active />

  return (
    <Row gutter={24}>
      <Col xs={24} md={8}>
        <Card style={{ textAlign: 'center' }}>
          <Avatar size={96} src={fileUrl(user.avatar)} style={{ backgroundColor: '#fa541c' }}>
            {displayName(user.displayName, user.username).slice(0, 1)}
          </Avatar>
          <Title level={4} style={{ margin: '12px 0 0' }}>{displayName(user.displayName, user.username)}</Title>
          <Space style={{ marginTop: 8 }}>
            <Tag color={user.status === 'ACTIVE' ? 'green' : 'default'}>
              {user.status === 'ACTIVE' ? '正常' : user.status === 'LOCKED' ? '已锁定' : '未激活'}
            </Tag>
            <Tag color="orange">
              {user.role === 'SUPER_ADMIN' ? '超级管理员' : user.role === 'ADMIN' ? '管理员' : '普通用户'}
            </Tag>
          </Space>
          <Descriptions column={1} size="small" style={{ marginTop: 16, textAlign: 'left' }}>
            <Descriptions.Item label="文章">{user.articleCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="评论">{user.commentCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="收藏">{user.favoriteCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="关注">{followStatus?.followingCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="粉丝">{followStatus?.followerCount ?? 0}</Descriptions.Item>
            <Descriptions.Item label="上次登录">{formatDate(user.lastLoginAt)}</Descriptions.Item>
          </Descriptions>
          {isMobile && (
            <Button
              danger
              block
              icon={<LogoutOutlined />}
              style={{ marginTop: 16 }}
              onClick={() => {
                logout()
                navigate(ROUTES.login, { replace: true })
              }}
            >
              退出登录
            </Button>
          )}
        </Card>
      </Col>
      <Col xs={24} md={16}>
        <Card>
          <Tabs
            className="mobile-tabs-scroll"
            tabBarGutter={12}
            items={[
              {
                key: 'articles',
                label: '我的文章',
                children: <MyArticlesTab userId={user.id!} navigate={navigate} />,
              },
              {
                key: 'categories',
                label: '收藏夹',
                children: <MyCategoriesTab />,
              },
              {
                key: 'following',
                label: '关注',
                children: <FollowListTab userId={user.id!} type="following" />,
              },
              {
                key: 'followers',
                label: '粉丝',
                children: <FollowListTab userId={user.id!} type="followers" />,
              },
              {
                key: 'profile',
                label: '编辑资料',
                children: (
                  <Form form={profileForm} layout="vertical" style={{ maxWidth: 480 }} onFinish={saveProfile}>
                    <Form.Item label="头像">
                      <Form.Item name="avatar" hidden><Input /></Form.Item>
                      <Upload showUploadList={false} customRequest={customUpload} accept="image/*">
                        <Button icon={<UploadOutlined />} loading={uploading}>上传新头像</Button>
                      </Upload>
                    </Form.Item>
                    <Form.Item label="显示名称" name="displayName" rules={[{ max: 50, message: '不超过 50 个字符' }]}>
                      <Input placeholder="给自己起个昵称" />
                    </Form.Item>
                    <Form.Item label="个人简介" name="bio">
                      <Input.TextArea rows={4} maxLength={200} showCount placeholder="介绍一下自己吧" />
                    </Form.Item>
                    <Form.Item>
                      <Button type="primary" htmlType="submit" loading={savingProfile}>保存资料</Button>
                    </Form.Item>
                  </Form>
                ),
              },
              {
                key: 'password',
                label: '修改密码',
                children: (
                  <Form form={pwdForm} layout="vertical" style={{ maxWidth: 480 }} onFinish={changePassword}>
                    <Form.Item label="当前密码" name="oldPassword" rules={[{ required: true, message: '请输入当前密码' }]}>
                      <Input.Password placeholder="当前密码" />
                    </Form.Item>
                    <Form.Item
                      label="新密码"
                      name="newPassword"
                      rules={NEW_PASSWORD_RULES}
                      hasFeedback
                    >
                      <Input.Password placeholder={PASSWORD_PLACEHOLDER} />
                    </Form.Item>
                    <Form.Item
                      label="确认新密码"
                      name="confirmPassword"
                      dependencies={['newPassword']}
                      rules={[
                        { required: true, message: '请再次输入新密码' },
                        ({ getFieldValue }) => ({
                          validator: (_, value) => (value === getFieldValue('newPassword') ? Promise.resolve() : Promise.reject(new Error('两次输入的密码不一致'))),
                        }),
                      ]}
                    >
                      <Input.Password placeholder="确认新密码" />
                    </Form.Item>
                    <Form.Item>
                      <Button type="primary" htmlType="submit" loading={savingPwd}>修改密码</Button>
                    </Form.Item>
                  </Form>
                ),
              },
            ]}
          />
        </Card>
      </Col>
    </Row>
  )
}

/* ---------------- 我的文章标签页 ---------------- */

function MyArticlesTab({ userId, navigate }: { userId: number; navigate: ReturnType<typeof useNavigate> }) {
  const { data: articles, loading, page, setPage, reload } = useAuthorArticles(userId)
  const articleMap = useArticleStore((s) => s.articleMap)
  const isMobile = useIsMobile()
  const { run } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '操作失败'),
  )

  const act = async (fn: () => Promise<unknown>, success: string) => {
    const ok = await run(async () => {
      await fn()
      return true
    })
    if (!ok) return
    message.success(success)
    reload()
  }

  if (loading) return <Skeleton active />
  if (!articles || articles.content.length === 0) {
    return <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="还没有文章，去写一篇吧" />
  }

  const renderActions = (article: ArticleListItemDTO) =>
    [
      <Button key="edit" size="small" icon={<EditOutlined />} onClick={() => navigate(ROUTES.edit(article.publicId ?? ''))}>编辑</Button>,
      article.status !== 'RELEASE' && (
        <Button key="publish" size="small" type="link" icon={<SendOutlined />} onClick={() => act(() => publishArticle(article.id!), '已发布')}>发布</Button>
      ),
      article.status !== 'ARCHIVE' && (
        <Button key="archive" size="small" type="link" icon={<FolderOpenOutlined />} onClick={() => act(() => archiveArticle(article.id!), '已归档')}>归档</Button>
      ),
      <Popconfirm key="del" title="确认删除这篇文章？" onConfirm={() => act(() => deleteArticle(article.id!), '已删除')}>
        <Button size="small" type="link" danger icon={<DeleteOutlined />}>删除</Button>
      </Popconfirm>,
    ].filter(Boolean) as React.ReactNode[]

  const renderMeta = (article: ArticleListItemDTO) => (
    <Space size={12} style={{ fontSize: 12 }}>
      <span>{formatDateTime(article.createdAt)}</span>
      <span>
        点赞{' '}
        {(article.id != null ? articleMap[article.id]?.likeCount : undefined)
          ?? article.likeCount
          ?? 0}
      </span>
      <span>
        评论{' '}
        {(article.id != null ? articleMap[article.id]?.commentCount : undefined)
          ?? article.commentCount
          ?? 0}
      </span>
    </Space>
  )

  return (
    <>
      {isMobile ? (
        <div>
          {articles.content.map((article) => (
            <div key={article.id} className="mobile-card" style={{ padding: 12, marginBottom: 12 }}>
              <Space size={8} wrap>
                <a
                  style={{ fontWeight: 600, wordBreak: 'break-word' }}
                  onClick={() => navigate(ROUTES.article(article.publicId ?? ''))}
                >
                  {article.title}
                </a>
                {article.status && (
                  <Tag color={ARTICLE_STATUS_META[article.status]?.color}>
                    {ARTICLE_STATUS_META[article.status]?.label}
                  </Tag>
                )}
              </Space>
              <div style={{ margin: '8px 0' }}>{renderMeta(article)}</div>
              <Space size={4} wrap>
                {renderActions(article)}
              </Space>
            </div>
          ))}
        </div>
      ) : (
        <List
          dataSource={articles.content}
          renderItem={(article) => (
            <List.Item key={article.id} actions={renderActions(article)}>
              <List.Item.Meta
                title={
                  <Space size={8}>
                    <a onClick={() => navigate(ROUTES.article(article.publicId ?? ''))}>{article.title}</a>
                    {article.status && (
                      <Tag color={ARTICLE_STATUS_META[article.status]?.color}>{ARTICLE_STATUS_META[article.status]?.label}</Tag>
                    )}
                  </Space>
                }
                description={renderMeta(article)}
              />
            </List.Item>
          )}
        />
      )}
      <div style={{ textAlign: 'center', marginTop: 16 }}>
        <Pagination
          current={page + 1}
          pageSize={articles.size}
          total={articles.totalElements}
          showSizeChanger={false}
          simple={isMobile}
          onChange={(p) => setPage(p - 1)}
        />
      </div>
    </>
  )
}

/* ---------------- 我的收藏夹标签页 ---------------- */

function MyCategoriesTab() {
  const [form] = Form.useForm<{ name: string; description?: string }>()
  const [searchKeyword, setSearchKeyword] = useState('')
  const isMobile = useIsMobile()

  // 进入页面即加载本人创建的收藏夹，无需先搜索关键词
  const { list, loading, create, remove } = useMyCategories({
    onError: (err) => message.error(err instanceof ApiError ? err.message : '收藏夹加载失败'),
  })
  const { run: runCreate, loading: creating } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '创建失败'),
  )
  const { run: runRemove } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '删除失败'),
  )

  // 搜索框仅在本人收藏夹范围内做客户端过滤，默认展示全部
  const keyword = searchKeyword.trim().toLowerCase()
  const filtered = keyword
    ? list.filter((c) => c.name?.toLowerCase().includes(keyword) || c.description?.toLowerCase().includes(keyword))
    : list

  const submitCreate = async (values: { name: string; description?: string }) => {
    const ok = await runCreate(async () => {
      await create({ name: values.name, description: values.description })
      return true
    })
    if (!ok) return
    message.success('收藏夹创建成功')
    form.resetFields()
  }

  const removeCategory = async (id: number) => {
    const ok = await runRemove(async () => {
      await remove(id)
      return true
    })
    if (ok) message.success('收藏夹已删除')
  }

  return (
    <Row gutter={24}>
      <Col xs={24} md={10}>
        <Card size="small" title="新建收藏夹">
          <Form form={form} layout="vertical" onFinish={submitCreate}>
            <Form.Item
              label="名称"
              name="name"
              rules={[
                { required: true, message: '请输入收藏夹名称' },
                { min: 2, max: 20, message: '名称长度 2-20 个字符' },
              ]}
            >
              <Input placeholder="例如：技术笔记、生活随笔" maxLength={20} showCount />
            </Form.Item>
            <Form.Item label="描述" name="description">
              <Input.TextArea rows={3} maxLength={100} showCount placeholder="描述这个收藏夹的用途（可选）" />
            </Form.Item>
            <Form.Item>
              <Button type="primary" htmlType="submit" icon={<PlusOutlined />} loading={creating}>创建收藏夹</Button>
            </Form.Item>
          </Form>
        </Card>
      </Col>
      <Col xs={24} md={14}>
        <Card
          size="small"
          title="搜索收藏夹"
          extra={
            isMobile ? undefined : (
              <Input.Search
                placeholder="输入关键词搜索"
                allowClear
                style={{ width: 200 }}
                onSearch={(v) => setSearchKeyword(v.trim())}
              />
            )
          }
        >
          {isMobile && (
            <Input.Search
              placeholder="输入关键词搜索"
              allowClear
              style={{ width: '100%', marginBottom: 12 }}
              onSearch={(v) => setSearchKeyword(v.trim())}
            />
          )}
          {loading ? (
            <Skeleton active />
          ) : filtered.length > 0 ? (
            <List
              dataSource={filtered}
              renderItem={(item) => (
                <List.Item
                  actions={[
                    <Popconfirm key="del" title="确认删除该收藏夹？" onConfirm={() => removeCategory(item.id!)}>
                      <Button size="small" type="link" danger icon={<DeleteOutlined />}>删除</Button>
                    </Popconfirm>,
                  ]}
                >
                  <List.Item.Meta
                    title={item.name}
                    description={item.description || '暂无描述'}
                  />
                </List.Item>
              )}
            />
          ) : (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={list.length > 0 ? '未找到匹配的收藏夹' : isMobile ? '还没有收藏夹，先在上方创建一个吧' : '还没有收藏夹，先在左侧创建一个吧'}
            />
          )}
        </Card>
      </Col>
    </Row>
  )
}

/* ---------------- 关注 / 粉丝列表标签页 ---------------- */

function FollowListTab({ userId, type }: { userId: number; type: 'followers' | 'following' }) {
  const navigate = useNavigate()
  const isMobile = useIsMobile()
  const { data, loading, page, setPage } = usePagedRequest<FollowUserDTO>(
    (currentPage, size) =>
      type === 'followers'
        ? getFollowers(userId, { page: currentPage, size })
        : getFollowing(userId, { page: currentPage, size }),
    { pageSize: 10, deps: [userId, type] },
  )

  if (loading) return <Skeleton active />
  if (!data || data.content.length === 0) {
    return (
      <Empty
        image={Empty.PRESENTED_IMAGE_SIMPLE}
        description={type === 'followers' ? '还没有粉丝' : '还没有关注任何人'}
      />
    )
  }

  return (
    <>
      <List
        dataSource={data.content}
        renderItem={(item) => (
          <List.Item key={item.id}>
            <List.Item.Meta
              avatar={
                <Avatar src={fileUrl(item.avatar)} style={{ backgroundColor: '#fa541c' }}>
                  {displayName(item.displayName, item.username).slice(0, 1)}
                </Avatar>
              }
              title={
                <Space size={8}>
                  <a onClick={() => item.publicId && navigate(ROUTES.user(item.publicId))}>
                    {displayName(item.displayName, item.username)}
                  </a>
                  {item.followedByMe && <Tag color="orange">已关注</Tag>}
                </Space>
              }
              description={
                <Text type="secondary" style={{ fontSize: 12 }}>
                  {item.bio || '这个人很神秘'} · 关注于 {formatDate(item.followedAt)}
                </Text>
              }
            />
          </List.Item>
        )}
      />
      <div style={{ textAlign: 'center', marginTop: 16 }}>
        <Pagination
          current={page + 1}
          pageSize={data.size}
          total={data.totalElements}
          showSizeChanger={false}
          simple={isMobile}
          onChange={(p) => setPage(p - 1)}
        />
      </div>
    </>
  )
}

export default function ProfilePage() {
  const { userId: userPublicId } = useParams<{ userId: string }>()
  // /u/:userId 中携带的是后端签发的 publicId（非自增 ID）
  return userPublicId ? <PublicProfile publicId={userPublicId} /> : <MyProfile />
}
