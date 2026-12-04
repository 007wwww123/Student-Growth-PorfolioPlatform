import { request } from './http'
import type { ExportTask } from './export'

/** 班级汇总 Excel。手机号/身份证号等敏感列由页面二次确认后直接导出。 */

export interface ClassExportRequest {
  classCode: string
  academicYear: string
  columns: string[]
}

export function createClassExport(body: ClassExportRequest): Promise<ExportTask> {
  return request<ExportTask>({ url: '/export/class', method: 'POST', data: body })
}
