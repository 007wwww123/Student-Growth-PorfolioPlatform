import { request } from './http'
import type { IdValue, StudentOption } from './types'

/**
 * 辅导员端「选择学生档案」接口。
 *
 * 与后端 {@code StudentOptionController} 对应：只返回导航字段（学生 ID、姓名、学号、班级），
 * 数据范围由服务端按登录身份收口——辅导员只拿到带班学生，管理员需持临时授权。
 * 前端不传「看谁的数据」，也不在前端做二次权限过滤。
 */

export interface StudentOptionQuery {
  /** 班级编码；为空表示数据范围内全部班级 */
  classCode?: string
  /** 姓名或学号模糊匹配 */
  keyword?: string
}

/** 查询当前登录人可选的学生；数据范围内没有学生时返回空数组。 */
export function fetchStudentOptions(query: StudentOptionQuery = {}): Promise<StudentOption[]> {
  const params: Record<string, string> = {}
  if (query.classCode) params.classCode = query.classCode
  if (query.keyword) params.keyword = query.keyword
  return request<StudentOption[]>({
    url: '/students/options',
    method: 'GET',
    params: Object.keys(params).length > 0 ? params : undefined,
  })
}

/**
 * 查该学生「实际有档案」的学年，按学年倒序。
 *
 * <p>导入/建档写入的是当前学年，而页面默认学年可能早于它；只按默认学年取数会出现
 * 「导入成功但打开是一片空白」。板块页因此先问服务端有哪些学年，再用存在的那个。
 * 数据范围与板块详情一致，越权会被服务端拒绝（EC-40302）。</p>
 */
export function fetchStudentYears(studentId: IdValue): Promise<string[]> {
  return request<string[]>({
    url: `/students/${studentId}/years`,
    method: 'GET',
  })
}
