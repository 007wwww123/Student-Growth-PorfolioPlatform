<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { isApiError, type ApiError } from '@/api/http'
import { appendMentorNote, correctMentorNote, fetchMentorSection, submitMentorFeedback } from '@/api/mentor'
import { submitSection, withdrawSection } from '@/api/sections'
import { fetchStudentYears } from '@/api/students'
import type { IdValue, MentorNoteVO, MentorSectionVO } from '@/api/types'
import { getUser } from '@/auth/session'
import { useStudentScope } from '@/auth/studentScope'
import PageHeader from '@/components/PageHeader.vue'
import StudentScopeBar from '@/components/StudentScopeBar.vue'
import StudentScopeEmpty from '@/components/StudentScopeEmpty.vue'
import { DEMO_STUDENT_ID, STATUS_LABELS, currentAcademicYear } from '@/sectionMeta'

/**
 * 板块六 导师寄语：独立谈话时间线页面。
 *
 * <p>本板块不使用 SectionShell：「没有主表字段值，全部内容在子表，
 * 一行一次谈话」，用「一张表单 + 一个字段网格」表达不了 N 次谈话，
 * 也没法表达「每条记录只能反馈一次」。页面直接消费后端下发的 notes 时间线。</p>
 *
 * <p>权限不在前端判定：canAppend / canFeedback 由服务端按角色与状态给出，
 * 这里只决定展示，后端仍会二次校验（越权追加 EC-40303 / EC-40302）。</p>
 *
 * <p>「看谁的时间线」与其他五板块同一口径：学生看自己；辅导员/管理员先选学生，
 * 未选择时不发请求。切换学生时清空旧数据并按请求序号丢弃过期响应。</p>
 */
const user = getUser()
const { isStaff, selected: scopedStudent } = useStudentScope()
/**
 * 当前学生：教师/管理员取显式选择，没有选择就是 null（不回落到演示学生，
 * 否则会一直显示同一个人，切换学生看起来「没生效」）。
 */
const studentId = computed<IdValue | null>(() =>
  isStaff.value ? scopedStudent.value?.studentId ?? null : user?.studentId ?? DEMO_STUDENT_ID,
)
const ready = computed(() => studentId.value != null)
/**
 * 学年：以该学生实际有档案的学年为准。
 *
 * <p>导入/建档写入当前学年，若这里固定用演示学年，新导入学生的时间线会一直是空的。</p>
 */
const academicYear = ref(currentAcademicYear())
const isStudent = computed(() => user?.role === 'STU')
const isCounselor = computed(() => user?.role === 'COU')

const section = ref<MentorSectionVO | null>(null)
const loading = ref(false)
const appending = ref(false)
const submitting = ref(false)
const withdrawing = ref(false)
const feedbacking = ref<IdValue | null>(null)
const error = ref<ApiError | null>(null)
const notice = ref('')

/** 追加表单初值。谈话日期默认今天，主题取字典第一项。 */
const today = new Date().toISOString().slice(0, 10)
const draft = reactive({
  talkDate: today,
  subject: '',
  topic: 'ACADEMIC',
  advice: '',
  starLevel: 0,
  internalRemark: '',
})
/** 以字符串 ID 为键：雪花 ID 可能是字符串，模板索引时统一 String()。 */
const feedbackDrafts = reactive<Record<string, string>>({})

/** 归档后更正：同一时刻只展开一条，避免多条表单同时编辑。 */
const correctingId = ref<IdValue | null>(null)
const correcting = ref(false)
const correctionDraft = reactive({ reason: '', advice: '' })

/** 主题选项以后端 fieldMeta 为准，接口未下发时才用兜底，避免前端再存一份字典。 */
const topicOptions = computed(() => {
  const meta = section.value?.fieldMeta?.find((item) => item.key === 'topic')
  return meta?.options ?? [
    { value: 'ACADEMIC', label: '学业规划' },
    { value: 'CAREER', label: '就业指导' },
    { value: 'PSYCH', label: '心理疏导' },
    { value: 'DAILY', label: '日常交流' },
  ]
})

const statusLabel = computed(() =>
  section.value ? (STATUS_LABELS[section.value.status] ?? section.value.status) : '',
)
const completenessText = computed(
  () => `${Number(section.value?.completeness ?? 0).toFixed(2).replace(/\.00$/, '')}%`,
)
const canWithdraw = computed(() => isStudent.value && section.value?.status === 'SUBMITTED')
const withdrawUsed = computed(() => (section.value?.withdrawCount ?? 0) >= 1)
/** 归档后仍可追加新记录；对已有记录有误时走「更正」通道，原文不动（BR-S07 / AC-027 的 MENTOR 侧）。 */
const isLocked = computed(() => section.value?.status === 'LOCKED')
const canCorrect = computed(() => isCounselor.value && isLocked.value)
const canSubmit = computed(
  () => isStudent.value && (section.value?.status === 'DRAFT' || section.value?.status === 'RETURNED'),
)

/** 每次加载的序号：切换学生后，慢响应不能覆盖当前学生的时间线。 */
let loadSeq = 0

/** 该学生实际有档案的学年；查不到时退回当前学年，由详情请求统一报错。 */
async function resolveAcademicYear(targetId: IdValue): Promise<string> {
  try {
    const years = await fetchStudentYears(targetId)
    const current = currentAcademicYear()
    if (years.length === 0) {
      return current
    }
    return years.includes(current) ? current : years[0]
  } catch {
    return currentAcademicYear()
  }
}

async function load(): Promise<void> {
  const seq = ++loadSeq
  const targetId = studentId.value
  error.value = null
  if (targetId == null) {
    section.value = null
    loading.value = false
    return
  }
  loading.value = true
  // 先清空：切换学生时不能把上一位学生的谈话记录留在页面上
  section.value = null
  try {
    academicYear.value = await resolveAcademicYear(targetId)
    if (seq !== loadSeq) {
      return
    }
    const data = await fetchMentorSection(targetId, academicYear.value)
    if (seq !== loadSeq) {
      return
    }
    section.value = data
  } catch (e) {
    if (seq !== loadSeq) {
      return
    }
    section.value = null
    error.value = isApiError(e) ? e : null
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

/** 写操作都必须有明确的学生；未选择时提示而不发请求。 */
function requireStudentId(): IdValue | null {
  if (studentId.value == null) {
    notice.value = '请先选择学生档案'
    return null
  }
  return studentId.value
}

async function onAppend(): Promise<void> {
  const targetId = requireStudentId()
  if (targetId == null) {
    return
  }
  error.value = null
  notice.value = ''
  appending.value = true
  try {
    await appendMentorNote(targetId, {
      academicYear: academicYear.value,
      talkDate: draft.talkDate,
      subject: draft.subject,
      topic: draft.topic,
      advice: draft.advice,
      starLevel: Number(draft.starLevel),
      internalRemark: draft.internalRemark,
    })
    notice.value = '谈话记录已追加。记录只可追加，发现有误请再追加一条更正记录。'
    draft.talkDate = today
    draft.subject = ''
    draft.topic = 'ACADEMIC'
    draft.advice = ''
    draft.starLevel = 0
    draft.internalRemark = ''
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    appending.value = false
  }
}

async function onFeedback(note: MentorNoteVO): Promise<void> {
  const targetId = requireStudentId()
  if (targetId == null) {
    return
  }
  error.value = null
  notice.value = ''
  feedbacking.value = note.id
  try {
    await submitMentorFeedback(targetId, note.id, {
      academicYear: academicYear.value,
      feedback: feedbackDrafts[String(note.id)] ?? '',
    })
    notice.value = '反馈已提交，该条谈话不可再次反馈。'
    delete feedbackDrafts[String(note.id)]
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    feedbacking.value = null
  }
}

/**
 * 打开某条记录的更正表单。原因预填「更正时间线第 N 条」，内容留空由辅导员填写，
 * 因为更正内容必须是对原记录的补充说明，不能默认复制原文。
 */
function openCorrection(note: MentorNoteVO, index: number): void {
  correctingId.value = note.id
  correctionDraft.reason = `更正时间线第 ${index + 1} 条（${note.talkDate}）的记录`
  correctionDraft.advice = ''
  notice.value = ''
}

function cancelCorrection(): void {
  correctingId.value = null
  correctionDraft.reason = ''
  correctionDraft.advice = ''
}

/** 原记录在时间线里的序号（1 起）；找不到时返回 0，模板里退化显示「—」。 */
function noteIndex(id: IdValue | null | undefined): number {
  if (id == null) {
    return 0
  }
  return (section.value?.notes ?? []).findIndex((item) => String(item.id) === String(id)) + 1
}

/** 归档后追加更正：只新增记录，原记录与学生既有反馈都不动（BR-S07）。 */
async function onCorrect(note: MentorNoteVO): Promise<void> {
  const targetId = requireStudentId()
  if (targetId == null) {
    return
  }
  const reason = correctionDraft.reason.trim()
  const advice = correctionDraft.advice.trim()
  if (reason.length < 5) {
    notice.value = '更正原因至少 5 个字'
    return
  }
  if (!advice) {
    notice.value = '请填写更正内容'
    return
  }
  error.value = null
  notice.value = ''
  correcting.value = true
  try {
    await correctMentorNote(targetId, {
      noteId: note.id,
      academicYear: academicYear.value,
      reason,
      advice,
    })
    notice.value = '更正记录已追加，原记录未改动。'
    cancelCorrection()
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    correcting.value = false
  }
}

async function onSubmit(): Promise<void> {
  const targetId = requireStudentId()
  if (targetId == null) {
    return
  }
  error.value = null
  notice.value = ''
  submitting.value = true
  try {
    await submitSection('mentor', targetId, academicYear.value)
    notice.value = '已提交，等待辅导员审核'
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    submitting.value = false
  }
}

async function onWithdraw(): Promise<void> {
  const targetId = requireStudentId()
  if (targetId == null) {
    return
  }
  error.value = null
  notice.value = ''
  withdrawing.value = true
  try {
    await withdrawSection('mentor', targetId, academicYear.value)
    notice.value = '已撤回，可继续补充后重新提交'
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    withdrawing.value = false
  }
}

function stars(level: number): string {
  return level > 0 ? '★'.repeat(level) : '—'
}

/** 学生切换（辅导员端选择器）即重新拉取；未选择时 load 内部只清空，不发请求。 */
watch(studentId, () => {
  notice.value = ''
  void load()
})

load()
</script>

<template>
  <section class="mentor" :class="{ 'mentor--student': isStudent }">
    <div v-if="isStudent" class="mentor__breadcrumb">我的成长档案 / 导师寄语</div>
    <!-- 与其他板块一致：标题固定在最上方，选学生的入口放在标题下方 -->
    <PageHeader
      title="导师寄语"
      desc="辅导员谈话记录时间线，按谈话日期倒序；每条记录学生可反馈一次。内部备注仅辅导员可见。"
    >
      <template #aside>
        <div v-if="section" class="mentor__state">
          <span class="mentor__completeness">完整度 {{ completenessText }}</span>
          <span class="tag" :class="`tag--${section.status}`">{{ statusLabel }}</span>
        </div>
      </template>
    </PageHeader>

    <!-- 辅导员/管理员：先选学生，再看谈话时间线 -->
    <StudentScopeBar v-if="isStaff" />

    <StudentScopeEmpty v-if="!ready" section-name="导师寄语" />

    <template v-else>
      <p v-if="notice" class="mentor__alert mentor__alert--success">{{ notice }}</p>
      <div v-if="error" class="mentor__alert mentor__alert--danger">
        <strong>{{ error.code }}</strong> {{ error.message }}
        <span v-if="error.traceId" class="mentor__trace">traceId：{{ error.traceId }}</span>
      </div>

      <p v-if="loading" class="mentor__loading">加载中…</p>

      <template v-else-if="section">
        <!-- 辅导员追加：只追加，不提供编辑/删除入口 -->
        <form v-if="section.canAppend" class="mentor__form" @submit.prevent="onAppend">
          <h2 class="mentor__subtitle">追加谈话记录</h2>
          <p class="mentor__hint">
            一行一次谈话，提交后不可修改或删除；发现有误时追加一条更正记录并注明「更正第 N 条」。
          </p>
          <div class="mentor__grid">
            <label class="mentor__field">
              <span>谈话日期 <em>*</em></span>
              <input v-model="draft.talkDate" type="date" :max="today" required />
            </label>
            <label class="mentor__field">
              <span>谈话分类 <em>*</em></span>
              <select v-model="draft.topic" required>
                <option v-for="option in topicOptions" :key="option.value" :value="option.value">
                  {{ option.label }}
                </option>
              </select>
            </label>
            <label class="mentor__field mentor__field--wide">
              <span>谈话主题／阶段性评价 <em>*</em>（2–500 字，学生可见）</span>
              <textarea v-model="draft.subject" rows="2" minlength="2" maxlength="500" required />
            </label>
            <label class="mentor__field mentor__field--wide">
              <span>建议与寄语 <em>*</em>（20–1000 字，学生可见）</span>
              <textarea v-model="draft.advice" rows="3" minlength="20" maxlength="1000" required />
            </label>
            <label class="mentor__field">
              <span>重要标记</span>
              <select v-model.number="draft.starLevel">
                <option :value="0">无</option>
                <option :value="1">★</option>
                <option :value="2">★★</option>
              </select>
            </label>
            <label class="mentor__field">
              <span>内部备注（仅辅导员，≤500 字）</span>
              <textarea v-model="draft.internalRemark" rows="2" maxlength="500" />
            </label>
          </div>
          <button class="mentor__btn mentor__btn--primary" type="submit" :disabled="appending">
            {{ appending ? '追加中…' : '追加记录' }}
          </button>
        </form>

        <h2 class="mentor__subtitle">谈话时间线（{{ section.notes.length }} 条）</h2>
        <p v-if="canCorrect" class="mentor__hint">
          板块已归档：新增内容仍以「追加记录」方式写入，已归档原文与追加记录的作者、时间都会保留；
          如发现已有记录有误，也可在对应记录上使用「追加更正」。
        </p>
        <p v-if="section.notes.length === 0" class="mentor__empty">
          暂无谈话记录。{{ isCounselor ? '可在上方追加第一条。' : '辅导员追加后会显示在这里。' }}
        </p>

        <ol class="mentor__timeline">
          <li v-for="(note, index) in section.notes" :key="note.id" class="mentor__card">
            <div class="mentor__card-head">
              <strong class="mentor__date">{{ note.talkDate }}</strong>
              <span class="mentor__topic">{{ note.topicLabel }}</span>
              <span class="mentor__stars">{{ stars(note.starLevel) }}</span>
              <span class="mentor__author">{{ note.authorLabel }}</span>
            </div>
            <p v-if="note.subject && !note.correctsNoteId" class="mentor__subject">{{ note.subject }}</p>
            <p class="mentor__advice">{{ note.advice }}</p>

            <!-- 更正记录：标明它针对哪一条，原文仍然保留在时间线里 -->
            <p v-if="note.correctsNoteId" class="mentor__correction-tag">
              更正记录 · 针对第 {{ noteIndex(note.correctsNoteId) || '—' }} 条<template v-if="note.correctionReason">
                ：{{ note.correctionReason }}</template>
            </p>

            <!-- 内部备注：学生端响应体里没有这个键，辅导员端才渲染 -->
            <p v-if="note.internalRemark" class="mentor__internal">
              内部备注：{{ note.internalRemark }}
            </p>

            <!-- 归档后更正：仅本班辅导员可见，只增不改 -->
            <div v-if="canCorrect" class="mentor__correction">
              <button
                v-if="correctingId !== note.id"
                class="mentor__btn mentor__btn--ghost"
                type="button"
                @click="openCorrection(note, index)"
              >
                追加更正
              </button>
              <form
                v-else
                class="mentor__correction-form"
                @submit.prevent="onCorrect(note)"
              >
                <label class="mentor__field">
                  <span>更正原因 <em>*</em>（5–255 字，写入审计）</span>
                  <input v-model="correctionDraft.reason" type="text" minlength="5" maxlength="255" required />
                </label>
                <label class="mentor__field">
                  <span>更正内容 <em>*</em>（≤1000 字，学生可见）</span>
                  <textarea v-model="correctionDraft.advice" rows="3" maxlength="1000" required />
                </label>
                <div class="mentor__correction-actions">
                  <button class="mentor__btn mentor__btn--primary" type="submit" :disabled="correcting">
                    {{ correcting ? '提交中…' : '提交更正' }}
                  </button>
                  <button class="mentor__btn" type="button" :disabled="correcting" @click="cancelCorrection">
                    取消
                  </button>
                </div>
              </form>
            </div>

            <div v-if="note.feedback" class="mentor__feedback">
              <strong>学生反馈与承诺</strong>
              <p>{{ note.feedback }}</p>
              <small v-if="note.feedbackAt">提交于 {{ note.feedbackAt }}</small>
            </div>
            <form
              v-else-if="isStudent && note.canFeedback"
              class="mentor__feedback-form"
              @submit.prevent="onFeedback(note)"
            >
              <label>
                <span>我的反馈与承诺（≤500 字，提交后不可修改）</span>
                <textarea v-model="feedbackDrafts[String(note.id)]" rows="2" maxlength="500" required />
              </label>
              <button class="mentor__btn" type="submit" :disabled="feedbacking === note.id">
                {{ feedbacking === note.id ? '提交中…' : '提交反馈' }}
              </button>
            </form>
            <p v-else-if="isStudent" class="mentor__locked">该条谈话已完成反馈</p>
          </li>
        </ol>

        <!-- 状态操作：与其余五板块同一套 submit / withdraw 端点 -->
        <div class="mentor__actions">
          <button
            v-if="canSubmit"
            class="mentor__btn mentor__btn--primary"
            type="button"
            :disabled="submitting"
            @click="onSubmit"
          >
            {{ submitting ? '提交中…' : '提交板块' }}
          </button>
          <button
            v-if="canWithdraw"
            class="mentor__btn"
            type="button"
            :disabled="withdrawing || withdrawUsed"
            @click="onWithdraw"
          >
            {{ withdrawing ? '撤回中…' : '撤回提交' }}
          </button>
          <span v-if="withdrawUsed" class="mentor__hint">撤回机会已用完（每板块一次）</span>
          <button class="mentor__btn mentor__btn--ghost" type="button" @click="load">重新加载</button>
        </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.mentor { display: flex; flex-direction: column; gap: 16px; }
.mentor__state { display: flex; align-items: center; gap: 10px; white-space: nowrap; }
.mentor__completeness { font-size: 13px; color: var(--text-muted, #6b7280); }
.mentor__subtitle { margin: 24px 0 10px; font-size: 16px; }
.mentor__hint, .mentor__locked { color: var(--text-muted, #6b7280); font-size: 12px; line-height: 1.6; }
.mentor__alert { margin-top: 14px; padding: 10px 14px; border-radius: 6px; font-size: 13px; }
.mentor__alert--success { background: #ecfdf5; color: #047857; }
.mentor__alert--danger { background: #fef2f2; color: #b91c1c; }
.mentor__trace { display: block; margin-top: 4px; opacity: 0.75; }
.mentor__loading, .mentor__empty { padding: 28px 0; color: var(--text-muted, #6b7280); font-size: 13px; }
.mentor__form {
  padding: 16px; border: 1px solid var(--border, #e5e7eb); border-radius: 8px;
  background: var(--surface, #fff);
}
.mentor__form .mentor__subtitle { margin-top: 0; }
.mentor__grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; margin: 12px 0;
}
.mentor__field { display: flex; flex-direction: column; gap: 6px; font-size: 13px; }
.mentor__field--wide { grid-column: 1 / -1; }
.mentor__field em { color: #dc2626; font-style: normal; }
.mentor__field input, .mentor__field select, .mentor__field textarea,
.mentor__feedback-form textarea {
  width: 100%; padding: 8px 10px; border: 1px solid var(--border, #d1d5db);
  border-radius: 6px; font: inherit; font-size: 13px; box-sizing: border-box;
  background: var(--surface, #fff); color: inherit;
}
.mentor__timeline { list-style: none; margin: 0; padding: 0; }
.mentor__card {
  position: relative; margin: 0 0 14px; padding: 16px 18px;
  border: 1px solid var(--border, #e5e7eb); border-left: 3px solid var(--primary, #2563eb);
  border-radius: 8px; background: var(--surface, #fff);
}
.mentor__card-head { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-bottom: 10px; }
.mentor__date { font-size: 14px; }
.mentor__topic { padding: 2px 8px; border-radius: 999px; background: #eff6ff; color: #1d4ed8; font-size: 12px; }
.mentor__stars { color: #f59e0b; font-size: 13px; }
.mentor__author { margin-left: auto; color: var(--text-muted, #6b7280); font-size: 12px; }
.mentor__subject {
  margin: 0 0 8px; padding: 8px 10px; border-radius: 6px;
  background: #f8fafc; color: var(--color-text, #111827);
  font-size: 13px; font-weight: 600; line-height: 1.7; white-space: pre-wrap;
}
.mentor__advice { margin: 0; font-size: 13px; line-height: 1.8; white-space: pre-wrap; }
.mentor__internal {
  margin: 10px 0 0; padding: 8px 10px; border-radius: 6px;
  background: #fffbeb; color: #92400e; font-size: 12px;
}
.mentor__correction-tag {
  margin: 10px 0 0; padding: 6px 10px; border-radius: 6px;
  background: #eef2ff; color: #4338ca; font-size: 12px;
}
.mentor__correction { margin-top: 12px; }
.mentor__correction-form {
  display: flex; flex-direction: column; gap: 8px;
  margin-top: 10px; padding: 12px; border: 1px dashed var(--border, #d1d5db);
  border-radius: 8px; background: #f9fafb;
}
.mentor__correction-actions { display: flex; gap: 10px; }
.mentor__feedback { margin-top: 12px; padding: 10px 12px; border-radius: 6px; background: #f9fafb; font-size: 12px; }
.mentor__feedback p { margin: 6px 0; font-size: 13px; line-height: 1.7; }
.mentor__feedback small { color: var(--text-muted, #6b7280); }
.mentor__feedback-form { display: flex; flex-direction: column; gap: 8px; margin-top: 12px; font-size: 12px; }
.mentor__feedback-form label { display: flex; flex-direction: column; gap: 6px; }
.mentor__actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 22px; }
.mentor__btn {
  padding: 8px 16px; border: 1px solid var(--border, #d1d5db); border-radius: 6px;
  background: var(--surface, #fff); color: inherit; font: inherit; font-size: 13px; cursor: pointer;
}
.mentor__btn:disabled { opacity: 0.55; cursor: not-allowed; }
.mentor__btn--primary { background: #2563eb; border-color: #2563eb; color: #fff; }
.mentor__btn--ghost { color: var(--text-muted, #6b7280); }
.mentor__breadcrumb { color: var(--color-text-muted); font-size: 12px; }
.mentor--student { gap: 20px; }
.mentor--student .mentor__subtitle { margin: 4px 0 0; }
.mentor--student .mentor__empty,
.mentor--student .mentor__card {
  margin: 0 0 16px;
  padding: 24px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
}
.mentor--student .mentor__card { color: var(--color-text); }
.mentor--student .mentor__completeness,
.mentor--student .mentor__hint,
.mentor--student .mentor__locked { color: var(--color-text-muted); }
.mentor--student .mentor__btn { min-height: 40px; border-color: var(--color-border); background: var(--color-surface); }
.mentor--student .mentor__btn--primary { background: var(--color-primary); border-color: var(--color-primary); color: #fff; }
.mentor--student .mentor__btn--ghost { color: var(--color-text-muted); }
@media (max-width: 700px) {
  .mentor--student :deep(.page-head) { flex-wrap: wrap; }
  .mentor--student .mentor__state { flex-wrap: wrap; }
}
@media (max-width: 640px) {
  .mentor__grid { grid-template-columns: 1fr; }
  .mentor__head { flex-direction: column; }
}
</style>
