/**
 * Markdown 正文渲染（文章详情 / 写文章预览共用）。
 * 支持 GFM 表格、删除线、任务列表；样式见 index.css 的 .markdown-body。
 * 正文图片点击后全屏预览（移动端小图看不清），Esc / 点击空白关闭。
 */
import { useCallback, useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import remarkBreaks from 'remark-breaks'

interface PreviewState {
  src: string
  alt: string
}

export default function MarkdownView({ content }: { content?: string }) {
  const [preview, setPreview] = useState<PreviewState | null>(null)

  const closePreview = useCallback(() => setPreview(null), [])

  useEffect(() => {
    if (!preview) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') closePreview()
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', onKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', onKeyDown)
    }
  }, [preview, closePreview])

  const handleClick = (event: React.MouseEvent<HTMLDivElement>) => {
    const target = event.target as HTMLElement | null
    if (target?.tagName !== 'IMG') return
    const image = target as HTMLImageElement
    // 图片可能被 <a> 包裹，点击时优先放大而不是跳转
    event.preventDefault()
    event.stopPropagation()
    setPreview({ src: image.currentSrc || image.src, alt: image.alt || '文章图片' })
  }

  return (
    <>
      <div className="markdown-body" onClick={handleClick}>
        {/* remark-breaks：把单个换行渲染为 <br>，保留诗歌等逐行排版 */}
        <ReactMarkdown remarkPlugins={[remarkGfm, remarkBreaks]}>{content || ''}</ReactMarkdown>
      </div>

      {preview
        ? createPortal(
            <div
              className="image-lightbox"
              role="dialog"
              aria-modal="true"
              aria-label="图片预览"
              onClick={closePreview}
            >
              <button
                type="button"
                className="image-lightbox__close"
                aria-label="关闭图片预览"
                onClick={closePreview}
              >
                ×
              </button>
              <img
                src={preview.src}
                alt={preview.alt}
                onClick={(event) => event.stopPropagation()}
              />
            </div>,
            document.body,
          )
        : null}
    </>
  )
}
