/**
 * 写文章 / 编辑文章（/write 与 /edit/:id 共用）。
 * 左表单右预览的双栏写作页：收藏夹列表拉取后作为多选（可选），封面走 /files/upload。
 */
import { useEffect, useMemo, useRef, useState } from 'react'
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Form,
  Input,
  Radio,
  Row,
  Select,
  Skeleton,
  Space,
  Tabs,
  Tag,
  Upload,
  message,
} from 'antd'
import type { UploadProps } from 'antd'
import { SaveOutlined, SendOutlined, UploadOutlined } from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import MarkdownView from '@/components/MarkdownView'
import { createArticle, getAllTags, getArticleByPublicId, getMyCategories, updateArticle, uploadFile } from '@/api'
import { ApiError } from '@/api/request'
import type { ArticleCreateRequest, ArticleStatus, TagDTO } from '@/types'
import { ROUTES } from '@/constants/routes'
import { useAsyncAction } from '@/hooks/useAsyncAction'
import { useAsyncData } from '@/hooks/useAsyncData'
import { useIsMobile } from '@/hooks/useBreakpoint'
import { compressImage } from '@/lib/image'
import { fileUrl, formatDateTime } from '@/utils'

type ArticleForm = Omit<ArticleCreateRequest, 'status'> & { status: ArticleStatus }

/** 本地草稿（仅新建文章，避免覆盖服务器上的已有内容） */
type LocalDraft = Partial<ArticleForm> & { savedAt?: number }

const LOCAL_DRAFT_KEY = 'blog.article.local_draft'

function readLocalDraft(): LocalDraft | null {
  try {
    const raw = localStorage.getItem(LOCAL_DRAFT_KEY)
    if (!raw) return null
    const parsed: unknown = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') return null
    const draft = parsed as LocalDraft
    // 完全空的草稿没有恢复价值
    if (!draft.title?.trim() && !draft.content?.trim()) return null
    return draft
  } catch {
    return null
  }
}

function writeLocalDraft(draft: LocalDraft): void {
  try {
    localStorage.setItem(LOCAL_DRAFT_KEY, JSON.stringify(draft))
  } catch {
    // 存储空间不足或隐私模式写入失败时忽略
  }
}

function clearLocalDraft(): void {
  try {
    localStorage.removeItem(LOCAL_DRAFT_KEY)
  } catch {
    // 忽略
  }
}

/** customRequest 入参类型，直接从 antd 推导，避免依赖 rc-upload 内部路径 */
type UploadRequestOption = Parameters<NonNullable<UploadProps['customRequest']>>[0]

export default function WritePage() {
  const { id: articlePublicId } = useParams<{ id: string }>()
  // /edit/:id 中携带的是后端签发的 publicId（非自增 ID）
  const isEdit = Boolean(articlePublicId)
  const isMobile = useIsMobile()
  const navigate = useNavigate()
  const [form] = Form.useForm<ArticleForm>()
  const [articleId, setArticleId] = useState<number | null>(null)
  const [loading, setLoading] = useState(isEdit)
  const [coverImage, setCoverImage] = useState<string>()
  const [pendingDraft, setPendingDraft] = useState<LocalDraft | null>(() =>
    isEdit ? null : readLocalDraft(),
  )
  const [draftSavedAt, setDraftSavedAt] = useState<number | null>(null)
  const draftTimerRef = useRef<number | null>(null)
  // 卸载时是否允许兜底写草稿（发布成功、正在恢复旧草稿等场景为 false）
  const canSaveDraftRef = useRef(!isEdit && !pendingDraft)
  const content = Form.useWatch('content', form)
  const tags = Form.useWatch('tags', form) as string[] | undefined

  const { data: categoriesData } = useAsyncData(() => getMyCategories().catch(() => []), [])
  const { data: allTagsData } = useAsyncData(() => getAllTags().catch(() => []), [])
  const categories = useMemo(() => categoriesData ?? [], [categoriesData])
  const allTags: TagDTO[] = useMemo(() => allTagsData ?? [], [allTagsData])

  const { loading: saving, run: runSave } = useAsyncAction((err) => {
    if (err instanceof ApiError) message.error(err.message)
  })
  const { loading: uploading, run: runUpload } = useAsyncAction((err) =>
    message.error(err instanceof ApiError ? err.message : '上传失败'),
  )

  useEffect(() => {
    if (!articlePublicId) return
    getArticleByPublicId(articlePublicId)
      .then((a) => {
        setArticleId(a.id ?? null)
        setCoverImage(a.coverImage ?? undefined)
        form.setFieldsValue({
          title: a.title ?? '',
          content: a.content ?? '',
          summary: a.summary ?? '',
          coverImage: a.coverImage ?? '',
          categoryIds: a.categories?.map((c) => c.id!).filter((v): v is number => Boolean(v)) ?? [],
          tags: a.tags ?? [],
          status: a.status ?? 'DRAFT',
        })
      })
      .catch(() => message.error('文章加载失败'))
      .finally(() => setLoading(false))
  }, [articlePublicId, form])

  const categoryOptions = useMemo(() => categories.map((c) => ({ label: c.name ?? '', value: c.id! })), [categories])
  const tagOptions = useMemo(() => allTags.map((t) => ({ label: t.name ?? '', value: t.name ?? '' })), [allTags])

  const customUpload = async (option: UploadRequestOption) => {
    const original = option.file as File
    // 封面在移动端上传前压缩到最长边 1920px，减少流量与上传时间
    const res = await runUpload(async () =>
      uploadFile(await compressImage(original, { maxEdge: 1920 }), () => undefined),
    )
    if (!res) return
    const url = res.fileUrl ?? res.fileName ?? ''
    setCoverImage(url)
    form.setFieldValue('coverImage', url)
    message.success('封面上传成功')
    // 封面上传不触发 onValuesChange，这里主动补一次本地草稿
    persistDraft({ coverImage: url })
  }

  /** 立即把当前表单写入本地草稿（新建文章） */
  function persistDraft(overrides?: Partial<LocalDraft>) {
    if (isEdit || pendingDraft) return
    const values = form.getFieldsValue() as Partial<ArticleForm>
    const draft: LocalDraft = {
      ...values,
      ...overrides,
      savedAt: Date.now(),
    }
    if (!draft.title?.trim() && !draft.content?.trim()) return
    writeLocalDraft(draft)
    setDraftSavedAt(draft.savedAt ?? Date.now())
  }

  /** 输入 800ms 后自动保存，避免每次按键都写 localStorage */
  const handleValuesChange = () => {
    if (isEdit || pendingDraft) return
    if (draftTimerRef.current) window.clearTimeout(draftTimerRef.current)
    draftTimerRef.current = window.setTimeout(() => persistDraft(), 800)
  }

  // 渲染后同步“当下是否允许保存草稿”，供卸载兜底使用
  canSaveDraftRef.current = !isEdit && !pendingDraft

  useEffect(() => {
    return () => {
      if (!draftTimerRef.current) return
      window.clearTimeout(draftTimerRef.current)
      if (!canSaveDraftRef.current) return
      // 用户输入后 800ms 内直接离开页面：把尚未落盘的输入补写一次
      const values = form.getFieldsValue() as Partial<ArticleForm>
      const draft: LocalDraft = { ...values, savedAt: Date.now() }
      if (draft.title?.trim() || draft.content?.trim()) writeLocalDraft(draft)
    }
  }, [form])

  const restoreDraft = () => {
    if (!pendingDraft) return
    form.setFieldsValue(pendingDraft)
    setCoverImage(pendingDraft.coverImage)
    setPendingDraft(null)
    message.success('已恢复本地草稿')
  }

  const discardDraft = () => {
    clearLocalDraft()
    setPendingDraft(null)
    setDraftSavedAt(null)
    message.info('已丢弃本地草稿')
  }

  const submit = async (status: ArticleStatus) => {
    const values = await form.validateFields()
    const payload = { ...values, status }
    const saved = await runSave(() =>
      isEdit
        ? updateArticle(articleId!, payload)
        : createArticle(payload as ArticleCreateRequest),
    )
    if (!saved) return
    if (!isEdit) {
      canSaveDraftRef.current = false
      if (draftTimerRef.current) window.clearTimeout(draftTimerRef.current)
      clearLocalDraft()
      setPendingDraft(null)
    }
    message.success(isEdit ? '文章已更新' : status === 'RELEASE' ? '文章已发布' : '草稿已保存')
    navigate(ROUTES.article(saved.publicId ?? ''))
  }

  if (loading) return <Card><Skeleton active paragraph={{ rows: 8 }} /></Card>

  return (
    <>
      <Form
        form={form}
        layout="vertical"
        onValuesChange={handleValuesChange}
        initialValues={{ status: 'DRAFT' as ArticleStatus, categoryIds: [], tags: [] }}
      >
        {pendingDraft && (
          <Alert
            style={{ marginBottom: 16 }}
            type="info"
            showIcon
            message="检测到未发布的本地草稿"
            description={`保存于 ${formatDateTime(
              pendingDraft.savedAt ? new Date(pendingDraft.savedAt).toISOString() : undefined,
            )}，是否恢复？`}
            action={
              <Space direction={isMobile ? 'vertical' : 'horizontal'} size={8}>
                <Button type="primary" size="small" onClick={restoreDraft}>
                  恢复
                </Button>
                <Button size="small" onClick={discardDraft}>
                  丢弃
                </Button>
              </Space>
            }
          />
        )}
        {isMobile && !isEdit && draftSavedAt && !pendingDraft && (
          <div style={{ marginBottom: 8, color: '#8c8c8c', fontSize: 12, textAlign: 'right' }}>
            草稿已自动保存到本机
          </div>
        )}
        <Row gutter={16}>
        <Col xs={24} lg={14}>
          <Card>
            <Form.Item name="title" rules={[
              { required: true, message: '请输入标题' },
              { min: 5, max: 100, message: '标题长度 5-100 个字符' },
            ]}>
              <Input size="large" placeholder="请输入标题（5-100 字）" maxLength={100} showCount />
            </Form.Item>

            <Form.Item label="正文" required>
              <Tabs
                items={[
                  {
                    key: 'edit',
                    label: '编辑（支持 Markdown）',
                    children: (
                      <Form.Item name="content" noStyle rules={[
                        { required: true, message: '请输入正文' },
                        { validator: (_, v: string) => (v && v.trim().length >= 20 ? Promise.resolve() : Promise.reject(new Error('正文至少 20 个字符'))) },
                      ]}>
                        <Input.TextArea
                          rows={isMobile ? 10 : 18}
                          placeholder="开始写作，支持 Markdown 语法…"
                          style={{ fontFamily: 'monospace' }}
                        />
                      </Form.Item>
                    ),
                  },
                  { key: 'preview', label: '预览', children: <MarkdownView content={content} /> },
                ]}
              />
            </Form.Item>

            <Form.Item name="summary" rules={[{ max: 200, message: '摘要不超过 200 字' }]}>
              <Input.TextArea rows={3} maxLength={200} showCount placeholder="摘要（可选，不填则由正文自动截取）" />
            </Form.Item>
          </Card>
        </Col>

        <Col xs={24} lg={10}>
          <Card title="发布设置" style={{ marginBottom: 16 }}>
            <Form.Item name="categoryIds" label="收藏夹">
              <Select
                mode="multiple"
                options={categoryOptions}
                placeholder="选择收藏夹（可选，可多选）"
                allowClear
                notFoundContent={categories.length === 0 ? '暂无可用收藏夹' : undefined}
              />
            </Form.Item>
            <Form.Item name="tags" label="标签">
              <Select
                mode="tags"
                placeholder="输入后回车添加标签，可从已有标签中选择或新建"
                tokenSeparators={[',']}
                options={tagOptions}
                filterOption={(input, option) =>
                  String(option?.label ?? '').toLowerCase().includes(input.toLowerCase())
                }
              />
            </Form.Item>
            <Form.Item name="status" label="状态">
              <Radio.Group
                optionType="button"
                buttonStyle="solid"
                options={[
                  { label: '草稿', value: 'DRAFT' },
                  { label: '发布', value: 'RELEASE' },
                  { label: '归档', value: 'ARCHIVE' },
                ]}
              />
            </Form.Item>
            {!isMobile && (
              <Space>
                <Button type="primary" loading={saving} onClick={() => void submit(form.getFieldValue('status') ?? 'DRAFT')}>
                  保存
                </Button>
                <Button loading={saving} onClick={() => void submit('RELEASE')}>直接发布</Button>
              </Space>
            )}
          </Card>

          <Card title="封面图">
            <Form.Item name="coverImage" hidden><Input /></Form.Item>
            {coverImage ? (
              <>
                <img
                  src={fileUrl(coverImage)}
                  alt="cover"
                  style={{
                    width: '100%',
                    maxHeight: isMobile ? 220 : 360,
                    objectFit: 'cover',
                    borderRadius: 8,
                    marginBottom: 12,
                  }}
                />
                <Button danger onClick={() => { setCoverImage(undefined); form.setFieldValue('coverImage', '') }}>
                  移除封面
                </Button>
              </>
            ) : (
              <Upload showUploadList={false} customRequest={customUpload} accept="image/*">
                <Button icon={<UploadOutlined />} loading={uploading}>上传封面</Button>
              </Upload>
            )}
          </Card>

          <Card title="标签预览" size="small" style={{ marginTop: 16 }}>
            <Space size={[8, 8]} wrap>
              {tags?.length ? (
                tags.map((t) => <Tag key={t} color="orange">{t}</Tag>)
              ) : (
                <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无标签" />
              )}
            </Space>
          </Card>
        </Col>
      </Row>
      </Form>

      {isMobile && (
        <div className="mobile-actionbar" role="group" aria-label="写作操作">
          <Button
            size="large"
            icon={<SaveOutlined />}
            loading={saving}
            style={{ flex: 1 }}
            onClick={() => void submit(isEdit ? form.getFieldValue('status') ?? 'DRAFT' : 'DRAFT')}
          >
            {isEdit ? '保存修改' : '存草稿'}
          </Button>
          <Button
            size="large"
            type="primary"
            icon={<SendOutlined />}
            loading={saving}
            style={{ flex: 1 }}
            onClick={() => void submit('RELEASE')}
          >
            发布
          </Button>
        </div>
      )}
    </>
  )
}
