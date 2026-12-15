/**
 * 状态文案与颜色映射常量。
 * 文章状态在个人中心、文章管理等多处展示，统一从这里读取，避免各页面各抄一份。
 */

/** 文章状态 → 展示文案与 Tag 颜色 */
export const ARTICLE_STATUS_META: Record<string, { label: string; color: string }> = {
  DRAFT: { label: '草稿', color: 'default' },
  RELEASE: { label: '已发布', color: 'green' },
  ARCHIVE: { label: '已归档', color: 'orange' },
}

/** 用户状态 → Tag 颜色 */
export const USER_STATUS_COLOR: Record<string, string> = {
  ACTIVE: 'green',
  INACTIVE: 'default',
  LOCKED: 'red',
}
