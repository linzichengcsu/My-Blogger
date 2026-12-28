/**
 * 分享按钮：优先调用 Web Share API（iOS Safari / Android Chrome / 微信内置浏览器支持时），
 * 不支持或分享失败时降级为复制链接。
 */
import { useState } from 'react'
import { message } from 'antd'

type SharePayload = { title?: string; text?: string; url?: string }

type ShareNavigator = Navigator & {
  share?: (data: SharePayload) => Promise<void>
  canShare?: (data: SharePayload) => boolean
}

async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
      return true
    }
  } catch {
    // 继续尝试旧式复制
  }
  try {
    const textarea = document.createElement('textarea')
    textarea.value = text
    textarea.setAttribute('readonly', '')
    textarea.style.position = 'fixed'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    const ok = document.execCommand('copy')
    document.body.removeChild(textarea)
    return ok
  } catch {
    return false
  }
}

export default function ShareButton({
  title,
  url,
  text,
  className,
  children,
}: {
  title?: string
  /** 站内路径或完整地址，例如 /articles/xxx */
  url: string
  text?: string
  className?: string
  children: React.ReactNode
}) {
  const [sharing, setSharing] = useState(false)

  const absoluteUrl = /^https?:\/\//.test(url)
    ? url
    : `${window.location.origin}${url.startsWith('/') ? '' : '/'}${url}`

  const handleShare = async () => {
    if (sharing) return
    setSharing(true)
    const nav = navigator as ShareNavigator
    const payload: SharePayload = { title, text, url: absoluteUrl }
    try {
      if (nav.share) {
        await nav.share(payload)
        return
      }
      const ok = await copyText(absoluteUrl)
      if (ok) message.success('链接已复制')
      else message.info(absoluteUrl)
    } catch (err) {
      // 用户主动取消分享时浏览器会抛 AbortError，不提示
      if ((err as { name?: string })?.name === 'AbortError') return
      const ok = await copyText(absoluteUrl)
      if (ok) message.success('链接已复制')
      else message.info(absoluteUrl)
    } finally {
      setSharing(false)
    }
  }

  return (
    <button
      type="button"
      className={className}
      onClick={(event) => {
        event.stopPropagation()
        void handleShare()
      }}
      disabled={sharing}
      aria-label={title ? `分享：${title}` : '分享'}
    >
      {children}
    </button>
  )
}
