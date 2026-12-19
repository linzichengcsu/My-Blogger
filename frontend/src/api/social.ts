/**
 * 用户社交接口：关注关系与私信。
 * 对应后端 FollowController（/api/users/{id}/follow*）与 PrivateMessageController（/api/messages/**）。
 */
import { http } from './request'
import type { PageQuery, PageResponse } from '../types/common'
import type {
  ConversationDTO,
  ConversationSummaryDTO,
  FollowStatusDTO,
  FollowUserDTO,
  PrivateMessageDTO,
  SyncedConversationDTO,
} from '../types/social'

/* ---------------- 关注关系 ---------------- */

/** 关注用户（需登录） */
export function followUser(userId: number): Promise<FollowStatusDTO> {
  return http.post<FollowStatusDTO>(`/users/${userId}/follow`)
}

/** 取消关注（需登录） */
export function unfollowUser(userId: number): Promise<FollowStatusDTO> {
  return http.del<FollowStatusDTO>(`/users/${userId}/follow`)
}

/** 查询关注状态与关注/粉丝计数（公开） */
export function getFollowStatus(userId: number): Promise<FollowStatusDTO> {
  return http.get<FollowStatusDTO>(`/users/${userId}/follow-status`)
}

/** 分页获取某用户的粉丝 */
export function getFollowers(
  userId: number,
  query: Pick<PageQuery, 'page' | 'size'> = {},
): Promise<PageResponse<FollowUserDTO>> {
  return http.get<PageResponse<FollowUserDTO>>(`/users/${userId}/followers`, { params: query })
}

/** 分页获取某用户关注的人 */
export function getFollowing(
  userId: number,
  query: Pick<PageQuery, 'page' | 'size'> = {},
): Promise<PageResponse<FollowUserDTO>> {
  return http.get<PageResponse<FollowUserDTO>>(`/users/${userId}/following`, { params: query })
}

/* ---------------- 私信 ---------------- */

/** 我的实时会话列表 */
export function getConversations(): Promise<ConversationSummaryDTO[]> {
  return http.get<ConversationSummaryDTO[]>('/messages/conversations')
}

/** 获取与某位用户的实时会话 */
export function getConversation(peerUserId: number): Promise<ConversationDTO> {
  return http.get<ConversationDTO>(`/messages/conversations/${peerUserId}`)
}

/** 发送私信（未互相关注时，对方回复前只能发送 1 条） */
export function sendPrivateMessage(peerUserId: number, content: string): Promise<PrivateMessageDTO> {
  return http.post<PrivateMessageDTO>(`/messages/conversations/${peerUserId}`, { content })
}

/** 用户主动同步私信记录（知情同意后才会写入数据库） */
export function syncPrivateMessages(peerUserId: number): Promise<SyncedConversationDTO> {
  return http.post<SyncedConversationDTO>(`/messages/conversations/${peerUserId}/sync`)
}

/** 已同步的私信记录列表（不含正文） */
export function getSyncedConversations(): Promise<SyncedConversationDTO[]> {
  return http.get<SyncedConversationDTO[]>('/messages/synced')
}

/** 查看某条已同步私信记录的正文 */
export function getSyncedConversation(peerUserId: number): Promise<SyncedConversationDTO> {
  return http.get<SyncedConversationDTO>(`/messages/synced/${peerUserId}`)
}
