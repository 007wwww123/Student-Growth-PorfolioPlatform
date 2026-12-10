import http, { request } from './http'
import type { IdValue, SectionCode } from './types'

/** 单人档案 Excel 导出（与班级汇总共用下载接口）。 */

const XLSX_TYPE = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export interface ExportTask {
  id: IdValue
  studentId: IdValue
  academicYear: string
  status: string
  fileName?: string
  expireAt: string
}

/**
 * 创建导出任务。
 *
 * <p>{@code sections} 为空时后端按「全部六个模块」处理；传入时只导出所选模块，
 * 后端再校验一遍模块编码，前端筛只是减少一次必然失败的请求。</p>
 */
export function createExportTask(
  studentId: IdValue,
  academicYear: string,
  sections?: SectionCode[],
): Promise<ExportTask> {
  const params: Record<string, string> = { academicYear }
  if (sections && sections.length > 0) {
    params.sections = sections.join(',')
  }
  return request<ExportTask>({
    url: `/export/profiles/${studentId}`,
    method: 'POST',
    params,
  })
}

/** 下载 Excel（二进制，不能走统一 Result 解包）；文件名优先用任务里后端生成的名字。 */
export async function downloadExport(taskId: IdValue, fileName?: string): Promise<void> {
  const response = await http.get(`/export/tasks/${taskId}/download`, { responseType: 'blob' })
  const blob = new Blob([response.data], { type: XLSX_TYPE })
  const link = document.createElement('a')
  const url = URL.createObjectURL(blob)
  link.href = url
  link.download = fileName || `export-${taskId}.xlsx`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}
