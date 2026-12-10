import { request } from './http'
import type { IdValue, PageResult, UserRole } from './types'

/** 账号管理接口与视图类型。 */

export interface AccountUser {
  id: IdValue
  username: string
  displayName: string
  role: UserRole
  roleLabel: string
  studentId?: IdValue
  studentNo?: string
  classCode?: string
  className?: string
  status: number
  lastLoginAt?: string
  /** 是否持系统管理位（只加系统能力，不改档案权限） */
  sysAdmin: boolean
  /** 是否持最高权限（全系统唯一，可授予/收回/转交） */
  superAdmin: boolean
  /** 授予人展示名；历史升位或从未授予时为空 */
  grantedByName?: string
  /** 授予时间 */
  grantedAt?: string
}

export interface CreateAccountPayload {
  username?: string
  displayName: string
  role: UserRole
  studentId?: IdValue
  password?: string
}

export interface CreateAccountResult {
  id: IdValue
  username: string
  displayName: string
  role: string
  roleLabel: string
  initialPassword: string
}

export interface ResetPasswordResult {
  userId: IdValue
  username: string
  newPassword: string
}

export interface BatchOpenResult {
  totalStudents: number
  created: number
  skipped: number
  accounts: Array<{
    studentId: IdValue
    studentNo: string
    studentName: string
    username: string
    initialPassword: string
  }>
}

export interface AccountQuery {
  role?: string
  status?: number
  keyword?: string
  pageNum?: number
  pageSize?: number
}

export function fetchAccounts(query: AccountQuery): Promise<PageResult<AccountUser>> {
  return request<PageResult<AccountUser>>({ url: '/account/users', method: 'GET', params: query })
}

export function createAccount(payload: CreateAccountPayload): Promise<CreateAccountResult> {
  return request<CreateAccountResult>({ url: '/account/users', method: 'POST', data: payload })
}

export function updateAccountStatus(id: IdValue, status: number): Promise<void> {
  return request<void>({ url: `/account/users/${id}/status`, method: 'PUT', data: { status } })
}

export function resetAccountPassword(id: IdValue): Promise<ResetPasswordResult> {
  return request<ResetPasswordResult>({
    url: `/account/users/${id}/reset-password`,
    method: 'POST',
  })
}

export function assignAccountRole(id: IdValue, role: UserRole): Promise<void> {
  return request<void>({ url: `/account/users/${id}/role`, method: 'PUT', data: { role } })
}

export function batchOpenAccounts(classCodes: string[]): Promise<BatchOpenResult> {
  return request<BatchOpenResult>({
    url: '/account/batch-open',
    method: 'POST',
    data: { classCodes },
  })
}

/**
 * 授予 / 收回系统管理位。
 *
 * <p>只有持最高权限的账号能调用；服务端会二次校验并返回 {@code EC-40304}。
 * 成功后目标账号的令牌版本递增，旧令牌下一次请求即失效。</p>
 */
export function grantSysAdmin(id: IdValue, enabled: boolean): Promise<void> {
  return request<void>({
    url: `/account/users/${id}/sys-admin`,
    method: 'PUT',
    data: { enabled },
  })
}

/** 转交最高权限：原持有人两个位清零、接收方两个位打开，双方令牌均失效。 */
export function transferSuperAdmin(targetUserId: IdValue): Promise<void> {
  return request<void>({
    url: '/account/super-admin/transfer',
    method: 'PUT',
    data: { targetUserId },
  })
}
