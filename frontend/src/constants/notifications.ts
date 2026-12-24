/**
 * 通知类型元信息与跳转目标（通知铃铛 / 通知中心共用）。
 */
import type { NotificationDTO } from '@/types'
import { ROUTES } from './routes'

/** 通知类型的图标前缀（纯文本 emoji，比引入 @ant-design/icons 更轻量） */
export const NOTIFICATION_TYPE_ICON: Record<string, string> = {
  COMMENT: '💬',
  REPLY: '↩️',
  LIKE_ARTICLE: '❤️',
  LIKE_COMMENT: '👍',
  FOLLOW: '👤',
  PRIVATE_MESSAGE: '✉️',
  SYSTEM: '📢',
}

/** 根据通知类型计算站内跳转路径；无可用目标时返回 null */
export function notificationTarget(n: NotificationDTO): string | null {
  if (n.type === 'FOLLOW' && n.sender?.publicId) return ROUTES.user(n.sender.publicId)
  if (n.type === 'PRIVATE_MESSAGE' && n.sender?.publicId) return ROUTES.message(n.sender.publicId)
  if (n.articlePublicId) return ROUTES.article(n.articlePublicId)
  return null
}
