import { request } from './http'
import type { IdValue, MentorNoteVO, MentorSectionVO } from './types'

/**
 * 板块六 导师寄语（MENTOR）接口封装。
 *
 * <p>与其余五板块共用 GET / PUT / submit / withdraw 四个端点（见 sections.ts），
 * 这里只封装本板块特有的子表能力：辅导员追加谈话、学生反馈一次。
 * 详情返回的是 MentorSectionVO（统一信封 + notes 时间线），不是普通表单，
 * 所以单独走一个 fetch 而不是复用 fetchSection。</p>
 */

/** 查询详情：统一信封 + 按 talkDate 倒序的谈话时间线。 */
export function fetchMentorSection(
  studentId: IdValue,
  academicYear?: string,
): Promise<MentorSectionVO> {
  return request<MentorSectionVO>({
    url: `/sections/mentor/${studentId}`,
    method: 'GET',
    params: academicYear ? { academicYear } : undefined,
  })
}

/** 追加一条谈话记录（仅本班辅导员；只追加，不修改不删除）。 */
export function appendMentorNote(
  studentId: IdValue,
  payload: {
    academicYear: string
    talkDate: string
    /** 谈话主题／阶段性评价，学生可见 */
    subject: string
    topic: string
    advice: string
    starLevel?: number
    internalRemark?: string
  },
): Promise<MentorNoteVO> {
  return request<MentorNoteVO>({
    url: `/sections/mentor/${studentId}/notes`,
    method: 'POST',
    data: payload,
  })
}

/** 对一条谈话提交学生反馈（仅本人，每条仅一次，提交后锁定）。 */
export function submitMentorFeedback(
  studentId: IdValue,
  noteId: IdValue,
  payload: { academicYear: string; feedback: string },
): Promise<MentorNoteVO> {
  return request<MentorNoteVO>({
    url: `/sections/mentor/${studentId}/notes/${noteId}/feedback`,
    method: 'POST',
    data: payload,
  })
}

/**
 * 归档后追加更正记录（仅本班辅导员，且板块已归档）。
 *
 * <p>BR-S07 要求档案只增不改：更正不是修改原文，而是新增一条指向原记录的记录，
 * 原文与学生的既有反馈都保持不变，时间线上仍能看到改过什么。</p>
 */
export function correctMentorNote(
  studentId: IdValue,
  payload: { noteId: IdValue; academicYear: string; reason: string; advice: string },
): Promise<MentorNoteVO> {
  return request<MentorNoteVO>({
    url: `/sections/mentor/${studentId}/corrections`,
    method: 'POST',
    data: payload,
  })
}
