import { request } from './http'

/**
 * AI 生成接口。
 *
 * <p>两个端点都是 GET：不写业务数据，只返回一段可展示的文本。身份与数据范围
 * 由服务端按登录态判断——学生永远是本人简历，教师/教务的统计范围也由服务端收口。</p>
 */

/** AI 生成的简历结果，对应后端 AiResumeVO。 */
export interface AiResume {
  studentId: number
  academicYear: string
  model: string
  cached: boolean
  generatedAt: string
  /** Markdown 正文 */
  content: string
}

/** AI 生成的现状总结，对应后端 AiSummaryVO。 */
export interface AiSummary {
  academicYear: string
  scopeLabel: string
  model: string
  cached: boolean
  generatedAt: string
  /** Markdown 正文 */
  content: string
}

/**
 * 模型生成通常 10–30 秒，超过 axios 默认的 15 秒会误报超时。
 * 只放大这两个请求，不影响其它接口。
 */
const AI_TIMEOUT_MS = 60_000

/** 学生生成本人简历。 */
export function generateResume(academicYear?: string): Promise<AiResume> {
  const params: Record<string, string> = {}
  if (academicYear) {
    params.academicYear = academicYear
  }
  return request<AiResume>({
    url: '/ai/resume',
    method: 'GET',
    params,
    timeout: AI_TIMEOUT_MS,
  })
}

/** 辅导员 / 查阅员 / 持授权管理员生成范围内现状总结。 */
export function generateSummary(academicYear?: string, classCode?: string): Promise<AiSummary> {
  const params: Record<string, string> = {}
  if (academicYear) {
    params.academicYear = academicYear
  }
  if (classCode) {
    params.classCode = classCode
  }
  return request<AiSummary>({
    url: '/ai/summary',
    method: 'GET',
    params,
    timeout: AI_TIMEOUT_MS,
  })
}
