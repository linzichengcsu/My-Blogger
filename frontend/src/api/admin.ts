/**
 * 管理后台接口（看板统计等）。
 * 对应 openapi.yaml：/api/admin/**
 * 统一使用 Result<T> 包装，request 层已解包，此处直接得到业务数据。
 */
import { http } from './request'
import type { DashboardStatsDTO } from '../types/dashboard'

/** 获取看板统计数据（仅管理员） */
export function getDashboardStats(): Promise<DashboardStatsDTO> {
  return http.get<DashboardStatsDTO>('/admin/dashboard/stats')
}
