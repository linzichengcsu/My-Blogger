/**
 * 写文章 / 编辑文章（/write 与 /edit/:id 共用）。
 * 左表单右预览的双栏写作页：收藏夹列表拉取后作为多选（可选），封面走 /files/upload。
 */
import { useEffect, useMemo, useState } from 'react'
import {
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
import { UploadOutlined } from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import MarkdownView from '@/components/MarkdownView'
import { createArticle, getAllTags, getArticleByPublicId, getMyCategories, updateArticle, uploadFile } from '@/api'
import { ApiError } from '@/api/request'
import type { ArticleCreateRequest, ArticleStatus, TagDTO } from '@/types'
import { ROUTES } from '@/constants/routes'
import { useAsyncAction } from '@/hooks/useAsyncAction'
import { useAsyncData } from '@/hooks/useAsyncData'
import { fileUrl } from '@/utils'

type ArticleForm = Omit<ArticleCreateRequest, 'status'> & { status: ArticleStatus }

/** customRequest 入参类型，直接从 antd 推导，避免依赖 rc-upload 内部路径 */
type UploadRequestOption = Parameters<NonNullable<UploadProps['customRequest']>>[0]

export default function WritePage() {
  const { id: articlePublicId } = useParams<{ id: string }>()
  // /edit/:id 中携带的是后端签发的 publicId（非自增 ID）
  const isEdit = Boolean(articlePublicId)
  const navigate = useNavigate()
  const [form] = Form.useForm<ArticleForm>()
  const [articleId, setArticleId] = useState<number | null>(null)
  const [loading, setLoading] = useState(isEdit)
  const [coverImage, setCoverImage] = useState<string>()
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
    const res = await runUpload(() => uploadFile(option.file as File, () => undefined))
    if (!res) return
    const url = res.fileUrl ?? res.fileName ?? ''
    setCoverImage(url)
    form.setFieldValue('coverImage', url)
    message.success('封面上传成功')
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
    message.success(isEdit ? '文章已更新' : status === 'RELEASE' ? '文章已发布' : '草稿已保存')
    navigate(ROUTES.article(saved.publicId ?? ''))
  }

  if (loading) return <Card><Skeleton active paragraph={{ rows: 8 }} /></Card>

  return (
    <Form
      form={form}
      layout="vertical"
      initialValues={{ status: 'DRAFT' as ArticleStatus, categoryIds: [], tags: [] }}
    >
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
                        <Input.TextArea rows={18} placeholder="开始写作，支持 Markdown 语法…" style={{ fontFamily: 'monospace' }} />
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
            <Space>
              <Button type="primary" loading={saving} onClick={() => void submit(form.getFieldValue('status') ?? 'DRAFT')}>
                保存
              </Button>
              <Button loading={saving} onClick={() => void submit('RELEASE')}>直接发布</Button>
            </Space>
          </Card>

          <Card title="封面图">
            <Form.Item name="coverImage" hidden><Input /></Form.Item>
            {coverImage ? (
              <>
                <img src={fileUrl(coverImage)} alt="cover" style={{ width: '100%', borderRadius: 8, marginBottom: 12 }} />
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
  )
}
