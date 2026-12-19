/**
 * 用户社交模块类型（关注关系 / 私信）。
 */

/** 当前用户与目标用户的关注关系及计数 */
export interface FollowStatusDTO {
  userId?: number
  following: boolean
  followedBy: boolean
  followerCount: number
  followingCount: number
}

/** 关注 / 粉丝列表条目 */
export interface FollowUserDTO {
  id?: number
  publicId?: string
  username?: string
  displayName?: string
  avatar?: string
  bio?: string
  followedAt?: string
  followedByMe?: boolean
}

/** 单条私信 */
export interface PrivateMessageDTO {
  id: string
  senderId: number
  senderName?: string
  content: string
  sentAt: string
  mine?: boolean
}

/** 实时私信会话 */
export interface ConversationDTO {
  peerId: number
  peerPublicId?: string
  peerUsername?: string
  peerDisplayName?: string
  peerAvatar?: string
  messages: PrivateMessageDTO[]
  connected: boolean
  canSend: boolean
  limitReason?: string
  lastMessageAt?: string
}

/** 私信会话摘要 */
export interface ConversationSummaryDTO {
  peerId: number
  peerPublicId?: string
  peerUsername?: string
  peerDisplayName?: string
  peerAvatar?: string
  lastMessage?: string
  lastMessageAt?: string
  connected: boolean
  canSend: boolean
}

/** 已同步的私信记录 */
export interface SyncedConversationDTO {
  peerId: number
  peerPublicId?: string
  peerUsername?: string
  peerDisplayName?: string
  peerAvatar?: string
  messageCount: number
  lastMessageAt?: string
  syncedAt: string
  messages?: PrivateMessageDTO[]
}
