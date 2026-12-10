import http, { request } from './http'
import type { IdValue } from './types'

/**
 * AI 生成接口。
 *
 * <p>两个端点都是 GET：不写业务数据，只返回一段可展示的文本。身份与数据范围
 * 由服务端按登录态判断——学生永远是本人简历，教师/教务的统计范围也由服务端收口。</p>
 */

/** 简历中的一条明细；bullet 表示用圆点引出。 */
export interface AiResumeLine {
  text: string
  bullet: boolean
}

/** 简历段内的一段经历或说明。 */
export interface AiResumeBlock {
  period: string
  organization: string
  role: string
  lines: AiResumeLine[]
}

/** 一个简历段落，例如「教育背景」。 */
export interface AiResumeSection {
  title: string
  blocks: AiResumeBlock[]
}

/** 一个基本信息字段。 */
export interface AiResumeBasic {
  label: string
  value: string
}

/** AI 生成的简历结果，对应后端 AiResumeVO。 */
export interface AiResume {
  studentId: IdValue
  academicYear: string
  model: string
  cached: boolean
  generatedAt: string
  /** 纯文本正文；旧数据没有结构化字段时作为兜底展示 */
  content: string
  /** 抬头下的一句话定位，可为空 */
  lead?: string
  /** 基本信息字段，按模板顺序成对展示 */
  basics?: AiResumeBasic[]
  /** 分段内容（不含基本信息） */
  sections?: AiResumeSection[]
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

const DOCX_TYPE = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'

/**
 * 下载简历 Word 文档。
 *
 * <p>与预览共用同一条生成链路：服务端命中缓存时不再重复调用模型，
 * 前端只负责按二进制下载，文件名优先取响应头里的 Content-Disposition。</p>
 */
export async function downloadResumeDocx(academicYear?: string): Promise<void> {
  const params: Record<string, string> = {}
  if (academicYear) {
    params.academicYear = academicYear
  }
  const response = await http.get('/ai/resume/docx', {
    params,
    responseType: 'blob',
    timeout: AI_TIMEOUT_MS,
  })
  const blob = new Blob([response.data], { type: DOCX_TYPE })
  const header = response.headers?.['content-disposition']
  const fileName = typeof header === 'string' ? parseFileName(header) : null
  const link = document.createElement('a')
  const url = URL.createObjectURL(blob)
  link.href = url
  link.download = fileName ?? 'resume.docx'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

/** 解析 `filename*=UTF-8''...` 与普通 `filename="..."` 两种写法。 */
function parseFileName(disposition: string): string | null {
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8?.[1]) {
    try {
      return decodeURIComponent(utf8[1])
    } catch {
      return utf8[1]
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain?.[1] ?? null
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
