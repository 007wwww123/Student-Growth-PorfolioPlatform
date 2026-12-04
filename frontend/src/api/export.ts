import http, { request } from './http'

/** 单人档案 Excel 导出（与班级汇总共用下载接口）。 */

const XLSX_TYPE = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export interface ExportTask {
  id: number
  studentId: number
  academicYear: string
  status: string
  fileName?: string
  expireAt: string
}

export function createExportTask(studentId: number, academicYear: string): Promise<ExportTask> {
  return request<ExportTask>({
    url: `/export/profiles/${studentId}`,
    method: 'POST',
    params: { academicYear },
  })
}

/** 下载 Excel（二进制，不能走统一 Result 解包）；文件名优先用任务里后端生成的名字。 */
export async function downloadExport(taskId: number, fileName?: string): Promise<void> {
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
