import { request } from './http'
import type { IdValue, PageResult } from './types'

/** 审计与登录日志。 */

export interface AuditLog {
  id: IdValue
  bizType: string
  targetType?: string
  targetId?: IdValue
  studentId?: IdValue
  sectionCode?: string
  fieldCode?: string
  action: string
  detail?: string
  operatorId?: IdValue
  operatorRole?: string
  traceId?: string
  createdAt: string
}

export interface LoginLog {
  id: IdValue
  userId?: IdValue
  username?: string
  success: number
  reason?: string
  ip?: string
  userAgent?: string
  createdAt: string
}

export interface AuditQuery {
  bizType?: string
  action?: string
  studentId?: IdValue
  operatorId?: IdValue
  from?: string
  to?: string
  pageNum?: number
  pageSize?: number
}

export interface LoginQuery {
  username?: string
  success?: number
  from?: string
  to?: string
  pageNum?: number
  pageSize?: number
}

export function fetchAuditLogs(query: AuditQuery): Promise<PageResult<AuditLog>> {
  return request<PageResult<AuditLog>>({ url: '/audit/logs', method: 'GET', params: query })
}

export function fetchLoginLogs(query: LoginQuery): Promise<PageResult<LoginLog>> {
  return request<PageResult<LoginLog>>({ url: '/audit/login-logs', method: 'GET', params: query })
}
