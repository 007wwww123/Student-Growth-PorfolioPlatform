import { request } from './http'
import type { IdValue, PageResult } from './types'

/** 变更记录与申诉。 */

export interface ChangeLog {
  id: IdValue
  studentId: IdValue
  studentName?: string
  sectionCode: string
  sectionName?: string
  bizType: string
  fieldCode?: string
  fieldName?: string
  oldValue?: string
  newValue?: string
  fromStatus?: string
  toStatus?: string
  operatorId?: IdValue
  operatorName?: string
  operatorRole?: string
  source?: string
  reason?: string
  createdAt: string
  appealId?: IdValue
  appealStatus?: string
}

export interface Appeal {
  id: IdValue
  changeId: IdValue
  studentId: IdValue
  studentName?: string
  sectionName?: string
  fieldName?: string
  oldValue?: string
  newValue?: string
  reason: string
  status: string
  approverName?: string
  approverRemark?: string
  createdAt: string
  approvedAt?: string
}

export interface ChangeQuery {
  studentId?: IdValue
  sectionCode?: string
  bizType?: string
  from?: string
  to?: string
  pageNum?: number
  pageSize?: number
}

export function fetchChanges(query: ChangeQuery): Promise<PageResult<ChangeLog>> {
  return request<PageResult<ChangeLog>>({ url: '/changes', method: 'GET', params: query })
}

export function createAppeal(changeId: IdValue, reason: string): Promise<Appeal> {
  return request<Appeal>({
    url: `/changes/${changeId}/appeals`,
    method: 'POST',
    data: { reason },
  })
}

export function fetchAppeals(status = '', pageNum = 1, pageSize = 20): Promise<PageResult<Appeal>> {
  return request<PageResult<Appeal>>({
    url: '/changes/appeals',
    method: 'GET',
    params: { status: status || undefined, pageNum, pageSize },
  })
}

export function approveAppeal(id: IdValue, remark: string): Promise<Appeal> {
  return request<Appeal>({ url: `/changes/appeals/${id}/approve`, method: 'POST', data: { remark } })
}

export function rejectAppeal(id: IdValue, remark: string): Promise<Appeal> {
  return request<Appeal>({ url: `/changes/appeals/${id}/reject`, method: 'POST', data: { remark } })
}
