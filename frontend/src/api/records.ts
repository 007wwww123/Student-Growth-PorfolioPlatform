import { request } from './http'
import type { IdValue } from './types'
import type { ImportResult } from './import'

/** 学业成果（成绩/证书/竞赛）接口与类型。 */

export interface Rank {
  id: IdValue
  academicYear: string
  classRank?: number
  majorRank?: number
  gpa?: number
  source: string
}

export interface Certificate {
  id: IdValue
  studentId: IdValue
  certType: string
  certName: string
  score?: string
  obtainDate: string
  verifyStatus: 'PENDING' | 'PASSED' | 'REJECTED'
  verifyRemark?: string
  verifyAt?: string
}

export interface AcademicEvent {
  id: IdValue
  studentId: IdValue
  eventType: string
  title: string
  roleName?: string
  level: string
  startDate: string
  endDate?: string
  description?: string
  verifyStatus: 'PENDING' | 'PASSED' | 'REJECTED'
  verifyRemark?: string
}

export interface AcademicRecords {
  enrollmentYear?: number
  certificatePresets: Array<{ certType: string; certName: string }>
  studentId: IdValue
  ranks: Rank[]
  certificates: Certificate[]
  events: AcademicEvent[]
  passedCertificates: number
  passedEvents: number
}

export interface CertificatePayload {
  certType: string
  certName: string
  score?: string
  obtainDate: string
}

export interface EventPayload {
  eventType: string
  title: string
  roleName?: string
  level: string
  startDate: string
  endDate?: string
  description?: string
}

export function fetchAcademicRecords(studentId: IdValue): Promise<AcademicRecords> {
  return request<AcademicRecords>({ url: `/academic/records/${studentId}`, method: 'GET' })
}

export function createCertificate(studentId: IdValue, payload: CertificatePayload): Promise<Certificate> {
  return request<Certificate>({
    url: `/academic/records/${studentId}/certificates`,
    method: 'POST',
    data: payload,
  })
}

export function verifyCertificate(
  studentId: IdValue,
  id: IdValue,
  status: 'PASSED' | 'REJECTED',
  remark?: string,
): Promise<Certificate> {
  return request<Certificate>({
    url: `/academic/records/${studentId}/certificates/${id}/verify`,
    method: 'PUT',
    data: { status, remark },
  })
}

export function createEvent(studentId: IdValue, payload: EventPayload): Promise<AcademicEvent> {
  return request<AcademicEvent>({
    url: `/academic/records/${studentId}/events`,
    method: 'POST',
    data: payload,
  })
}

export function verifyEvent(
  studentId: IdValue,
  id: IdValue,
  status: 'PASSED' | 'REJECTED',
  remark?: string,
): Promise<AcademicEvent> {
  return request<AcademicEvent>({
    url: `/academic/records/${studentId}/events/${id}/verify`,
    method: 'PUT',
    data: { status, remark },
  })
}


function uploadImport<T>(url: string, file: File): Promise<T> {
  const form = new FormData()
  form.append('file', file)
  return request<T>({
    url,
    method: 'POST',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function importRanks(file: File): Promise<ImportResult> {
  return uploadImport<ImportResult>('/academic/records/import/ranks/execute', file)
}

export function importCertificates(file: File): Promise<ImportResult> {
  return uploadImport<ImportResult>('/academic/records/import/certificates/execute', file)
}