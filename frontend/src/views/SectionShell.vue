<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import FieldList from '@/components/FieldList.vue'
import PageHeader from '@/components/PageHeader.vue'
import PendingHint from '@/components/PendingHint.vue'
import StudentScopeBar from '@/components/StudentScopeBar.vue'
import StudentScopeEmpty from '@/components/StudentScopeEmpty.vue'
import { isApiError, type ApiError } from '@/api/http'
import { getUser } from '@/auth/session'
import { useStudentScope } from '@/auth/studentScope'
import {
  confirmPendingField,
  fetchSection,
  rejectPendingField,
  saveSection,
  submitSection,
  withdrawSection,
} from '@/api/sections'
import { createExportTask, downloadExport } from '@/api/export'
import { fetchStudentYears } from '@/api/students'
import type { IdValue, SectionCode, SectionVO } from '@/api/types'
import { formatValue, formFromFields, renderFieldsOf, type PendingItem } from '@/fieldMeta'
import { DEMO_STUDENT_ID, SECTIONS, SECTION_MAP, STATUS_LABELS, currentAcademicYear } from '@/sectionMeta'

/**
 * 板块页面的公共外壳。
 *
 * 六个板块的交互完全一致（查详情 → 改草稿 → 提交 → 必要时撤回），差异只在字段清单。
 * 字段清单以服务端下发的 fieldMeta 为准（arc_field_def 是唯一来源，含控件类型、
 * 枚举选项与「当前角色能不能写」），sectionMeta 只在接口未提供 fieldMeta 时兜底。
 *
 * 板块特有的展示（如生活心理的关注提示）走 `above` 作用域插槽，不往外壳里塞业务分支；
 * 派生字段（后端只算不落库、界面上不该让人填的）通过 `hiddenKeys` 移出表单网格。
 *
 * <b>看谁的档案</b>：学生看自己（会话里的 studentId）；辅导员/管理员必须先在上方
 * 「学生档案」里选定一名学生，未选择时不发请求、只显示选择引导。切换学生时外壳
 * 会清空旧内容并按请求序号丢弃过期响应，保证页面上永远只有当前学生的内容。
 */
const props = withDefaults(
  defineProps<{
    code: SectionCode
    /** 不渲染到表单网格的字段短名：派生值由板块页自己用插槽展示 */
    hiddenKeys?: string[]
  }>(),
  { hiddenKeys: () => [] },
)

const meta = computed(() => SECTION_MAP[props.code])
const section = ref<SectionVO | null>(null)
const form = ref<Record<string, string>>({})
/** 载入时的表单快照：用于识别「脱敏值没改过」，避免把 138****1234 当成新值提交。 */
const initialForm = ref<Record<string, string>>({})
const loading = ref(false)
const saving = ref(false)
const submitting = ref(false)
const withdrawing = ref(false)
const confirmingWithdraw = ref(false)
const error = ref<ApiError | null>(null)
const notice = ref('')
const exporting = ref(false)
/** 导出模块多选：默认全选，保持「一键导出整份档案」的旧习惯。 */
const exportPanelOpen = ref(false)
const exportSections = ref<SectionCode[]>(SECTIONS.map((item) => item.code))
const allExportSelected = computed(() => exportSections.value.length === SECTIONS.length)
/** 表单有未保存修改；35 秒定时器只在这种情况下自动保存。 */
const dirty = ref(false)

/** 学生看自己的档案；辅导员/管理员先选学生，未选择时不加载任何板块数据。 */
const user = getUser()
const { isStaff, selected: scopedStudent } = useStudentScope()

/**
 * 当前要展示的学生。
 *
 * <p>学生账号取会话里的 studentId；教师/管理员取显式选择，没有选择就是 null。
 * 这里<b>不再回落到演示学生</b>——回落正是「切换学生后内容没变」的根因。</p>
 */
const studentId = computed<IdValue | null>(() =>
  isStaff.value ? scopedStudent.value?.studentId ?? null : user?.studentId ?? DEMO_STUDENT_ID,
)

/**
 * 当前展示的学年。
 *
 * <p>学年不再写死成演示学年：导入/建档写的是「当前学年」，而页面原来固定取 2025-2026-1，
 * 于是新导入的学生明明有档案，打开却是一片空白。现在每次加载先问服务端「这名学生有哪些学年」，
 * 当前学年在列表里就用当前学年，否则用最新的一年（学生跨年未填时也能看到最近档案）。</p>
 */
const academicYear = ref(currentAcademicYear())

/** 解析该学生实际有档案的学年；接口失败时退回当前学年，由随后的详情请求统一报错。 */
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

/** 教师/管理员视角：需要选择条；学生视角不需要。 */
const needsPick = computed(() => isStaff.value)

/** 已确定学生，可以渲染板块内容。 */
const ready = computed(() => studentId.value != null)

/** 每次加载的序号：切换学生后，先发出的慢响应不能覆盖后发出的快响应。 */
let loadSeq = 0

/**
 * 表单是否真的被改过。
 *
 * <p>不能只看「form 变了」：载入详情时会对 form 做一次整体赋值，watcher 在 nextTick 才跑，
 * 那时 loading 已经是 false，于是每次打开页面都会被判成「有改动」，35 秒后自动保存把整份
 * 表单原值再提交一遍。对学生来说这会用表单里的旧值覆盖刚提交的待确认值（或者把它改成「清空」），
 * 表现就是「我改的手机号又变回去了」。因此用「与载入快照比对」来判定脏值。</p>
 */
function changedFromInitial(): boolean {
  const current = form.value
  const initial = initialForm.value
  const keys = Object.keys(current)
  if (keys.length !== Object.keys(initial).length) {
    return true
  }
  return keys.some((key) => (current[key] ?? '') !== (initial[key] ?? ''))
}

watch(form, () => {
  if (loading.value || !section.value) {
    return
  }
  dirty.value = changedFromInitial()
}, { deep: true })

/**
 * 管理员只配置字段权限，不编辑档案内容。
 *
 * <p>后端保存接口对 ADMIN 统一返回 EC-40303，这里再截一层，避免管理员点了保存才发现
 * 没有权限；强制只读也保证即使某个字段的 editable 位被误配为 true，也不会在管理端出现输入框。</p>
 */
const isAdmin = computed(() => user?.role === 'ADMIN')
/**
 * 查阅员（教务处 / 学院领导）：全院只读。
 *
 * <p>服务端对查阅员返回的 {@code editable} 恒为 false，写接口也会返回 EC-40303；
 * 这里再显式收口，避免字段权限被误配后管理端出现输入框。</p>
 */
const isViewer = computed(() => user?.role === 'VIEWER')
/** 没有详情（未选学生 / 加载中 / 出错）时一律不可编辑，避免对着空白表单提交。 */
const editable = computed(
  () => section.value != null && section.value.editable && !isAdmin.value && !isViewer.value,
)
const statusLabel = computed(() =>
  section.value ? (STATUS_LABELS[section.value.status] ?? section.value.status) : '',
)

/** 学生本人才有撤回入口；辅导员与管理员进入时只看得到只读内容。 */
const isStudent = computed(() => user?.role === 'STU')
/**
 * 提交/撤回是学生本人的动作（后端 {@code ProfileWorkflowService} 也只在
 * 「学生本人 + 自己的档案」时才放行）。辅导员能改本班维护的字段，但不能替学生提交，
 * 因此这里按角色收口，避免按钮点下去必然 403。
 */
const canSubmit = computed(
  () => isStudent.value && editable.value
    && (section.value?.status === 'DRAFT' || section.value?.status === 'RETURNED'),
)
const canWithdraw = computed(() => isStudent.value && section.value?.status === 'SUBMITTED')
const withdrawUsed = computed(() => (section.value?.withdrawCount ?? 0) >= 1)

/**
 * 退回提示（退回理由必须让学生看见）。
 *
 * 理由由后端详情接口带回，仅在「已退回」状态下下发；学生重新提交后后端不再返回，
 * 这里自然隐藏，不会把旧意见当成当前结论。
 */
const returnNote = computed(() => {
  const current = section.value
  if (!current?.reviewReason) {
    return null
  }
  return { reason: current.reviewReason, at: current.reviewedAt ?? '' }
})

/** 完成度由服务端按必填字段现算，前端只负责展示。 */
const completenessText = computed(
  () => `${Number(section.value?.completeness ?? 0).toFixed(2).replace(/\.00$/, '')}%`,
)

const fields = computed(() =>
  renderFieldsOf(section.value?.fieldMeta, meta.value.fields).filter(
    (field) => !props.hiddenKeys.includes(field.key),
  ),
)

/** 基本信息按用途展示，未列出的新字段仍保留在其他信息中。 */
const basicGroups = computed(() => {
  const groups = [
    { title: '学籍信息', desc: '学校维护的个人及学籍资料', keys: ['name', 'studentNo', 'gender', 'nation', 'idCard', 'nativePlace', 'classId', 'majorId', 'dormNo'] },
    { title: '联系方式', desc: '保持联系方式准确，方便学校与你取得联系', keys: ['phone', 'email', 'emergencyContact', 'emergencyPhone'] },
    { title: '其他信息', desc: '照片与家庭相关信息', keys: ['photo', 'econLevel', 'familyStructure'] },
  ]
  const known = new Set(groups.flatMap((group) => group.keys))
  return groups.map((group, index) => ({
    ...group,
    fields: fields.value.filter((field) => group.keys.includes(field.key) || (index === 2 && !known.has(field.key))),
  })).filter((group) => group.fields.length > 0)
})
const studentBasic = computed(() => isStudent.value && props.code === 'basic')

/**
 * 学校维护、需辅导员确认的字段被学生改过之后，新值先进入待确认区。
 *
 * <p>确认角色是<b>该班现任辅导员</b>（后端 {@code PendingFieldService} 按带班关系判定，
 * 学生本人不能确认自己的值，管理员不参与业务数据修改）。因此这里只把待确认值渲染出来，
 * 操作按钮由 {@code canConfirmPending} 决定是否出现——学生端只看到「等待辅导员确认」，
 * 辅导员从「学生档案」选到这名学生后可直接在本页确认或驳回。</p>
 */
const pendingItems = computed<PendingItem[]>(() => {
  const metas = section.value?.fieldMeta ?? []
  return metas
    .filter((item) => item.pendingConfirm === true)
    .map((item) => ({
      key: item.key,
      label: item.fieldName,
      current: formatValue(section.value?.fields?.[item.key]),
      pending: formatValue(item.pendingValue),
    }))
})

/** 只有本班辅导员能处理待确认值；学生与管理员只读。 */
const canConfirmPending = computed(() => user?.role === 'COU' && ready.value)
/** 正在确认/驳回的字段 key，用于禁用该行按钮。 */
const pendingProcessing = ref<string | null>(null)

async function onConfirmPending(key: string): Promise<void> {
  const meta = section.value?.fieldMeta?.find((item) => item.key === key)
  const targetId = studentId.value
  if (!meta || targetId == null) {
    return
  }
  pendingProcessing.value = key
  error.value = null
  notice.value = ''
  try {
    await confirmPendingField(
      props.code,
      targetId,
      meta.fieldCode,
      section.value?.academicYear ?? academicYear.value,
    )
    // 先 reload 再落提示：load() 开头会清空 notice，顺序反了提示会被自己抹掉
    await load()
    notice.value = `已确认「${meta.fieldName}」的修改，新值即刻生效`
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    pendingProcessing.value = null
  }
}

async function onRejectPending(key: string): Promise<void> {
  const meta = section.value?.fieldMeta?.find((item) => item.key === key)
  const targetId = studentId.value
  if (!meta || targetId == null) {
    return
  }
  pendingProcessing.value = key
  error.value = null
  notice.value = ''
  try {
    await rejectPendingField(
      props.code,
      targetId,
      meta.fieldCode,
      section.value?.academicYear ?? academicYear.value,
    )
    await load()
    notice.value = `已驳回「${meta.fieldName}」的修改，档案保留原值`
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    pendingProcessing.value = null
  }
}

/** 字段级错误：field -> 提示文案，用于在输入框下方就地提示。 */
const fieldHints = computed<Record<string, string>>(() => {
  const hints: Record<string, string> = {}
  for (const detail of error.value?.details ?? []) {
    if (detail.field) {
      hints[detail.field] = detail.message ?? detail.reason ?? '校验未通过'
    }
  }
  return hints
})

async function load(): Promise<void> {
  const seq = ++loadSeq
  const targetId = studentId.value
  error.value = null
  notice.value = ''
  confirmingWithdraw.value = false

  if (targetId == null) {
    // 未选定学生：清空而不是沿用上一位学生的数据（否则报错/刷新时会残留别人的档案）
    section.value = null
    form.value = {}
    initialForm.value = {}
    dirty.value = false
    loading.value = false
    return
  }

  loading.value = true
  // 先清空：切换学生到新数据返回之间，页面上不能继续显示上一位学生的字段
  section.value = null
  form.value = {}
  initialForm.value = {}
  dirty.value = false
  try {
    const year = await resolveAcademicYear(targetId)
    if (seq !== loadSeq) {
      return
    }
    academicYear.value = year
    const data = await fetchSection(props.code, targetId, year)
    // 期间又切了学生/板块：丢弃过期响应，避免慢请求覆盖当前学生的内容（串档）
    if (seq !== loadSeq) {
      return
    }
    section.value = data
    form.value = formFromFields(data.fields, renderFieldsOf(data.fieldMeta))
    initialForm.value = { ...form.value }
    dirty.value = false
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

/**
 * 组装保存请求体。
 *
 * <p>后端 SaveDTO 是 {@code { academicYear, fields: {...} }} 的信封结构，不是扁平表单；
 * 同时只提交「当前角色可写」的字段——学校维护的字段（SIS/SYS）混进请求会被整体拒绝（403），
 * 而不是忽略该字段。没有可写字段时返回 null，由调用方提示，不发无效请求。</p>
 */
function buildPayload(): Record<string, unknown> | null {
  const values: Record<string, unknown> = {}
  for (const field of fields.value) {
    if (!field.editable) {
      continue
    }
    const raw = (form.value[field.key] ?? '').trim()
    // 脱敏字段（手机、身份证）载入时展示的是掩码值；没改过就代表「保持原值」，
    // 不能把 138****1234 当新值提交，否则会被格式校验拦下或写坏数据。
    if (raw === (initialForm.value[field.key] ?? '').trim()) {
      continue
    }
    if (field.type === 'tags') {
      values[field.key] = raw === ''
        ? null
        : raw.split(/[,，、]/).map((item) => item.trim()).filter(Boolean)
    } else if (field.type === 'number') {
      values[field.key] = raw === '' ? null : Number(raw)
    } else {
      values[field.key] = raw === '' ? null : raw
    }
  }
  if (Object.keys(values).length === 0) {
    return null
  }
  return {
    academicYear: section.value?.academicYear ?? academicYear.value,
    fields: values,
  }
}

function toggleAllExport(): void {
  exportSections.value = allExportSelected.value ? [] : SECTIONS.map((item) => item.code)
}

async function onExport(): Promise<void> {
  const targetId = studentId.value
  if (exporting.value || targetId == null) {
    return
  }
  if (exportSections.value.length === 0) {
    notice.value = '请至少选择一个导出模块'
    return
  }
  exporting.value = true
  error.value = null
  try {
    const task = await createExportTask(targetId, academicYear.value, exportSections.value)
    await downloadExport(task.id, task.fileName)
    notice.value = `已按所选 ${exportSections.value.length} 个模块生成 Excel（链接 24 小时内有效）`
    exportPanelOpen.value = false
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    exporting.value = false
  }
}

async function onSave(): Promise<void> {
  const targetId = studentId.value
  if (targetId == null) {
    notice.value = '请先选择学生档案'
    return
  }
  error.value = null
  notice.value = ''
  const payload = buildPayload()
  if (!payload) {
    notice.value = '当前没有可修改的字段'
    return
  }
  saving.value = true
  try {
    await saveSection(props.code, targetId, payload)
    notice.value = '草稿已保存'
    dirty.value = false
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    saving.value = false
  }
}

async function onSubmit(): Promise<void> {
  const targetId = studentId.value
  if (targetId == null) {
    notice.value = '请先选择学生档案'
    return
  }
  submitting.value = true
  error.value = null
  notice.value = ''
  try {
    const changes = buildPayload()
    if (changes) await saveSection(props.code, targetId, changes)
    await submitSection(
      props.code,
      targetId,
      section.value?.academicYear ?? academicYear.value,
    )
    notice.value = '已提交，等待审核'
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    submitting.value = false
  }
}

/**
 * 撤回提交。
 *
 * 全生命周期只允许一次：按钮在有撤回记录后保持禁用，且后端再校验一次（EC-40903）。
 * 前端禁用只是减少一次必然失败的请求，不作为权限判断。
 */
async function onWithdraw(): Promise<void> {
  const targetId = studentId.value
  if (targetId == null) {
    notice.value = '请先选择学生档案'
    confirmingWithdraw.value = false
    return
  }
  if (withdrawUsed.value) {
    notice.value = '撤回次数已用完，每个板块只能撤回一次'
    confirmingWithdraw.value = false
    return
  }
  withdrawing.value = true
  error.value = null
  notice.value = ''
  try {
    await withdrawSection(
      props.code,
      targetId,
      section.value?.academicYear ?? academicYear.value,
    )
    notice.value = '已撤回，可继续修改后重新提交'
    confirmingWithdraw.value = false
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
    confirmingWithdraw.value = false
  } finally {
    withdrawing.value = false
  }
}

watch([() => props.code, studentId], () => {
  void load()
}, { immediate: true })
/** 35 秒无操作自动保存；只在可编辑且有改动时触发，避免空提交。 */
async function autoSave(): Promise<void> {
  const targetId = studentId.value
  if (targetId == null || !editable.value || !dirty.value || saving.value || submitting.value) return
  const payload = buildPayload()
  if (!payload) return
  saving.value = true
  try {
    await saveSection(props.code, targetId, payload)
    // 保存成功即把当前表单作为新快照，否则下一轮仍会被判成「有改动」而重复提交
    initialForm.value = { ...form.value }
    dirty.value = false
    const now = new Date().toLocaleTimeString("zh-CN", { hour: "2-digit", minute: "2-digit" })
    notice.value = `已自动保存 ${now}`
  } catch {
    // 自动保存失败不覆盖用户当前输入；保留 dirty，下一轮重试
  } finally {
    saving.value = false
  }
}

const autoSaveTimer = setInterval(autoSave, 35000)

onBeforeUnmount(() => clearInterval(autoSaveTimer))
</script>

<template>
  <section class="board" :class="{ 'board--student': isStudent, 'board--student-basic': studentBasic }">
    <div v-if="isStudent" class="board__breadcrumb">我的成长档案 / {{ meta.name }}</div>
    <!-- 页头永远在最上方：有没有选学生都先渲染标题，切换学生时标题不跳位置 -->
    <PageHeader :title="meta.name" :desc="meta.summary">
      <template #aside>
        <div v-if="section" class="board__state">
          <span class="board__completeness">完整度 {{ completenessText }}</span>
          <span class="tag" :class="`tag--${section.status}`">{{ statusLabel }}</span>
          <button
            v-if="!isAdmin"
            type="button"
            class="btn btn--small"
            :disabled="exporting"
            @click="exportPanelOpen = true"
          >
            {{ exporting ? '生成中…' : '导出 Excel' }}
          </button>
        </div>
      </template>
    </PageHeader>

    <div v-if="studentBasic" class="board__guide">
      <strong>请核对你的基本信息</strong>
      <p>学籍信息由学校维护；可编辑字段以实际权限为准。修改部分信息后可能需要辅导员确认。</p>
    </div>

    <!-- 导出模块多选：只导出勾选模块，全部勾选时仍是一个包含六模块的工作簿 -->
    <div v-if="exportPanelOpen" class="export">
      <div class="export__head">
        <div>
          <strong>选择导出模块</strong>
          <p>只导出勾选的模块；勾选全部六个时，生成一个包含全部模块的 Excel 文件。</p>
        </div>
        <button type="button" class="btn btn--ghost btn--small" @click="exportPanelOpen = false">
          关闭
        </button>
      </div>
      <div class="export__grid">
        <label v-for="item in SECTIONS" :key="item.code" class="export__item">
          <input v-model="exportSections" type="checkbox" :value="item.code" />
          <span>{{ item.name }}</span>
        </label>
      </div>
      <div class="export__actions">
        <button type="button" class="btn btn--small" @click="toggleAllExport">
          {{ allExportSelected ? '清空' : '全选' }}
        </button>
        <span class="export__hint">已选 {{ exportSections.length }} / {{ SECTIONS.length }} 个模块</span>
        <span class="export__spacer" />
        <button type="button" class="btn" @click="exportPanelOpen = false">取消</button>
        <button
          type="button"
          class="btn btn--primary"
          :disabled="exporting || exportSections.length === 0"
          @click="onExport"
        >
          {{ exporting ? '生成中…' : '确认导出' }}
        </button>
      </div>
    </div>

    <!-- 辅导员/管理员：先选学生，再看板块。未选择时不加载任何板块数据 -->
    <StudentScopeBar v-if="needsPick" />
    <StudentScopeEmpty v-if="needsPick && !ready" :section-name="meta.name" />

    <template v-if="ready">
      <!-- 管理员模式：只读查看 + 跳转本板块的权限配置，不允许借板块页改内容 -->
      <div v-if="isAdmin" class="alert alert--admin">
        <strong>管理员只读</strong>
        <span>
          管理员只负责配置字段编辑权限，不能修改板块内容。需要调整「谁能改哪个字段」请前往
          <RouterLink :to="{ path: '/admin/permissions', query: { section: props.code } }">
            本板块字段权限
          </RouterLink>。
        </span>
      </div>

      <!-- 查阅员模式：全院只读，提供回到「全院学生」筛选页的入口 -->
      <div v-else-if="isViewer" class="alert alert--viewer">
        <strong>查阅员只读</strong>
        <span>
          可查看全院学生本板块的全部内容并导出 Excel，不能新增、编辑、删除或提交数据。
          按学院 / 班级筛选学生请前往
          <RouterLink to="/college-students">全院学生</RouterLink>。
        </span>
      </div>

      <!-- 退回理由：学生必须能看到被退回的原因，不能只给一个「已退回」标签 -->
      <div v-if="returnNote" class="alert alert--return">
        <div class="alert__head">
          <strong>当前板块被退回</strong>
          <span v-if="returnNote.at" class="alert__time">{{ returnNote.at }}</span>
        </div>
        <p class="alert__reason">{{ returnNote.reason }}</p>
        <p v-if="section?.status === 'RETURNED'" class="alert__tip">
          修改后重新提交即可再次进入审核。
        </p>
      </div>

      <p v-if="notice" class="alert alert--success">{{ notice }}</p>

      <div v-if="error" class="alert alert--danger">
        <div class="alert__head">
          <strong>{{ error.code }}</strong>
          <span>{{ error.message }}</span>
        </div>
        <ul v-if="error.details?.length" class="alert__details">
          <li v-for="(detail, index) in error.details" :key="index">
            {{ detail.field ?? '字段' }}：{{ detail.message ?? detail.reason ?? '校验未通过' }}
          </li>
        </ul>
        <p v-if="error.code === 'EC-40903'" class="alert__tip">
          撤回只有一次机会，已撤回过的板块不能再撤回。
        </p>
        <p v-if="error.traceId" class="alert__trace">traceId：{{ error.traceId }}</p>
      </div>

      <p v-if="loading" class="board__loading">加载中…</p>

      <template v-else-if="section">
        <!-- 板块自定义区：只读派生值、板块级提示等由各板块页通过插槽补，外壳不写业务分支 -->
        <slot name="above" :section="section" :fields="fields" :status-label="statusLabel" />

        <!-- 待确认区：学生只读（等待辅导员确认），辅导员可就地确认 / 驳回 -->
        <PendingHint
          :items="pendingItems"
          :actionable="canConfirmPending"
          :processing="pendingProcessing"
          @confirm="onConfirmPending"
          @reject="onRejectPending"
        />

        <div :class="{ 'basic-layout': studentBasic }">
        <form class="board__form" @submit.prevent="onSave">
          <template v-if="studentBasic">
            <section v-for="group in basicGroups" :key="group.title" class="basic-group">
              <div class="basic-group__head"><h2>{{ group.title }}</h2><p>{{ group.desc }}</p></div>
              <FieldList :fields="group.fields" :form="form" :errors="fieldHints" :readonly="isAdmin || isViewer" :student-id="studentId ?? undefined" class="basic-fields" />
            </section>
          </template>
          <FieldList v-else :fields="fields" :form="form" :errors="fieldHints" :readonly="isAdmin || isViewer" :student-id="studentId ?? undefined" :class="{ 'basic-fields': isStudent }" />

          <div class="board__actions">
            <!-- 可编辑：草稿 / 已退回。辅导员只改本班维护字段，提交动作始终由学生本人发起 -->
            <template v-if="editable">
              <button type="submit" class="btn btn--primary" :disabled="saving">
                {{ saving ? '保存中…' : '保存草稿' }}
              </button>
              <button
                v-if="canSubmit"
                type="button"
                class="btn"
                :disabled="submitting"
                @click="onSubmit"
              >
                {{ submitting ? '提交中…' : '提交板块' }}
              </button>
              <span v-else-if="!isStudent" class="board__lock">
                辅导员可修改本班维护字段，提交/撤回由学生本人完成
              </span>
            </template>

            <!-- 已提交：学生可撤回一次 -->
            <template v-else-if="canWithdraw">
              <button
                type="button"
                class="btn btn--danger-ghost"
                :disabled="withdrawing || withdrawUsed"
                @click="confirmingWithdraw = true"
              >
                {{ withdrawing ? '撤回中…' : '撤回提交' }}
              </button>
              <span class="board__lock">
                审核前可撤回一次（已用 {{ section.withdrawCount ?? 0 }}/1）
              </span>
            </template>

            <span v-else class="board__lock">
              {{ isViewer ? '查阅员为只读角色，当前内容仅供查阅' : '当前状态不可编辑' }}
            </span>

            <button type="button" class="btn btn--ghost" @click="load">重新加载</button>
          </div>

          <!-- 撤回二次确认：说明后果与次数限制，避免误点 -->
          <div v-if="confirmingWithdraw" class="confirm">
            <p class="confirm__text">
              撤回后该板块回到「草稿」状态，需要重新提交；每个板块只能撤回一次，确定撤回吗？
            </p>
            <div class="confirm__actions">
              <button
                type="button"
                class="btn"
                :disabled="withdrawing"
                @click="confirmingWithdraw = false"
              >
                取消
              </button>
              <button type="button" class="btn btn--danger" :disabled="withdrawing" @click="onWithdraw">
                {{ withdrawing ? '撤回中…' : '确认撤回' }}
              </button>
            </div>
          </div>
        </form>
        <aside v-if="studentBasic && section" class="basic-aside">
          <section class="basic-aside__panel">
            <h2>档案状态</h2>
            <div class="basic-aside__row"><span>当前状态</span><strong>{{ statusLabel }}</strong></div>
            <div class="basic-aside__row"><span>完整度</span><strong>{{ completenessText }}</strong></div>
            <p>状态与完整度根据当前档案信息计算。</p>
            <button v-if="!isAdmin" type="button" class="btn" :disabled="exporting" @click="exportPanelOpen = true">{{ exporting ? '生成中…' : '导出 Excel' }}</button>
          </section>
          <section class="basic-aside__tips"><h2>填写说明</h2><p>请检查个人信息是否准确。如学校维护的信息有误，请联系辅导员。</p><p>提交后可查看审核状态。</p></section>
        </aside>
        </div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.board--student { gap: 20px; }
.board--student:not(.board--student-basic) .board__form { padding: 24px; border-radius: 10px; box-shadow: none; }
.board--student .board__actions { flex-wrap: wrap; }
.board--student-basic { gap: 20px; }
.board--student-basic { max-width: none; }
.basic-layout { display: grid; grid-template-columns: minmax(0, 1fr) 260px; gap: 20px; align-items: start; }
.board--student-basic .board__form { min-width: 0; }
.basic-aside { display: flex; flex-direction: column; gap: 16px; }
.basic-aside__panel, .basic-aside__tips { padding: 20px; border-radius: 10px; background: #fcfdff; border: 1px solid #e1e8f0; }
.basic-aside__panel h2, .basic-aside__tips h2 { margin: 0 0 16px; font-size: 16px; }
.basic-aside__row { display: flex; justify-content: space-between; gap: 12px; padding: 12px 0; border-bottom: 1px solid #e1e8f0; color: #64788a; font-size: 13px; }
.basic-aside__row strong { color: #1d3047; }
.basic-aside__panel p, .basic-aside__tips p { color: #64788a; font-size: 12px; line-height: 1.7; }
.basic-aside__panel .btn { width: 100%; }
.board__breadcrumb { color: #64788a; font-size: 12px; }
.board--student-basic :deep(.page-head__title) { color: #1d3047; font-size: 28px; line-height: 1.3; }
.board--student-basic :deep(.page-head__desc) { margin-top: 8px; }
.board__guide { padding: 16px 20px; border-radius: 10px; background: #eef5fc; color: #163f76; }
.board__guide p { margin: 4px 0 0; color: #536b80; font-size: 13px; }
.board--student-basic .board__form { padding: 0; border: 0; background: transparent; box-shadow: none; gap: 16px; }
.basic-group { padding: 24px; border: 1px solid #e1e8f0; border-radius: 10px; background: #fcfdff; }
.basic-group__head { margin-bottom: 24px; }
.basic-group__head h2 { margin: 0; color: #1d3047; font-size: 16px; }
.basic-group__head p { margin: 6px 0 0; color: #64788a; font-size: 13px; }
.basic-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; }
.basic-fields :deep(.field) { display: flex; min-width: 0; flex-direction: column; gap: 8px; }
.basic-fields :deep(.field__label) { padding: 0; }
.basic-fields :deep(.field__control-wrap) { width: 100%; }
.basic-fields :deep(.field__control) { min-height: 42px; }
.board--student-basic .board__actions { border-top: 0; flex-wrap: wrap; }
@media (max-width: 700px) {
  .basic-layout { grid-template-columns: minmax(0, 1fr); }
  .basic-fields { grid-template-columns: minmax(0, 1fr); }
  .board--student-basic :deep(.page-head) { flex-wrap: wrap; }
  .board--student-basic .board__state { flex-wrap: wrap; }
}

.board {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.board__state {
  display: flex;
  align-items: center;
  gap: 10px;
}

.board__completeness {
  color: var(--color-text-muted);
  font-size: 12px;
}

.alert--return {
  border: 1px solid #fed7aa;
  background: #fff7ed;
  color: #9a3412;
}

.alert--admin {
  display: flex;
  gap: 10px;
  border: 1px solid #bfdbfe;
  background: #eff6ff;
  color: #1e40af;
}

.alert--admin a {
  color: #1d4ed8;
  font-weight: 600;
  text-decoration: underline;
}

.alert--viewer {
  display: flex;
  gap: 10px;
  border: 1px solid #fde68a;
  background: #fffbeb;
  color: #92400e;
}

.alert--viewer a {
  color: #b45309;
  font-weight: 600;
  text-decoration: underline;
}

.alert__reason {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
}

.alert__time {
  font-size: 12px;
  opacity: 0.75;
}

.alert__tip {
  margin: 6px 0 0;
  font-size: 12px;
  opacity: 0.85;
}

.board__loading {
  color: var(--color-text-muted);
}

.board__form {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 20px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  box-shadow: var(--shadow);
}

.board__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-top: 4px;
  border-top: 1px dashed var(--color-border);
}

.board__lock {
  color: var(--color-text-muted);
  font-size: 12px;
}

.confirm {
  padding: 12px 14px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: var(--color-danger-bg);
}

.confirm__text {
  margin: 0;
  color: var(--color-danger);
  font-size: 13px;
}

.confirm__actions {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.btn {
  padding: 7px 14px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-text);
}

.btn:hover:not(:disabled) {
  border-color: #cbd5e1;
  background: #f9fafb;
}

.btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.btn--primary {
  border-color: var(--color-primary);
  background: var(--color-primary);
  color: #fff;
}

.btn--primary:hover:not(:disabled) {
  border-color: var(--color-primary-dark);
  background: var(--color-primary-dark);
}

.btn--danger {
  border-color: var(--color-danger);
  background: var(--color-danger);
  color: #fff;
}

.btn--danger-ghost {
  border-color: #fecaca;
  color: var(--color-danger);
}

.btn--ghost {
  border-color: transparent;
  color: var(--color-text-muted);
}

.alert {
  margin: 0;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
}

.alert--success {
  border: 1px solid #bbf7d0;
  background: var(--color-success-bg);
  color: var(--color-success);
}

.alert--danger {
  border: 1px solid #fecaca;
  background: var(--color-danger-bg);
  color: var(--color-danger);
}

.alert__head {
  display: flex;
  gap: 8px;
}

.alert__details {
  margin: 6px 0 0;
  padding-left: 18px;
}

.alert__trace {
  margin: 6px 0 0;
  color: #b45454;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.btn--small {
  padding: 4px 9px;
  font-size: 12.5px;
}

.export {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid #bfdbfe;
  border-radius: var(--radius);
  background: #eff6ff;
}

.export__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.export__head strong {
  color: #1e3a8a;
  font-size: 13.5px;
}

.export__head p {
  margin: 4px 0 0;
  color: #1e40af;
  font-size: 12.5px;
  line-height: 1.5;
}

.export__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px 12px;
}

.export__item {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 7px 10px;
  border: 1px solid #dbeafe;
  border-radius: 6px;
  background: #fff;
  color: #1f2937;
  font-size: 13px;
  cursor: pointer;
}

.export__item input {
  accent-color: var(--color-primary);
}

.export__actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.export__hint {
  color: #1e40af;
  font-size: 12px;
}

.export__spacer {
  flex: 1;
}
</style>
