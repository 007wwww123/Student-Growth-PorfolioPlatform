<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import { fetchDashboardOverview } from '@/api/dashboard'
import { generateSummary, type AiSummary } from '@/api/ai'
import { isApiError } from '@/api/http'
import type { ClassProgress, DashboardOverview, SectionProgress } from '@/api/types'
import { getUser } from '@/auth/session'
import { DEMO_ACADEMIC_YEAR, SECTIONS } from '@/sectionMeta'

/**
 * 总览页。
 *
 * <p>辅导员与持临时授权的管理员看到的是本学年进度聚合：学生数、完成数、待审量、
 * 退回率、平均审核时长、六板块状态分布与班级进度；学生仍然只看六个板块入口——
 * 学生本人进度在各板块页面与审核详情的完成标记里，重复一套聚合只会带来两份口径。</p>
 *
 * <p>聚合数字全部由服务端算好，页面只做百分比换算用于条形宽度、给小时数补单位，
 * 不在这里重新累加或推导完成率、退回率与平均审核时长。</p>
 */
const user = getUser()

const canSeeOverview = computed(
  () =>
    user?.role === 'COU' ||
    user?.role === 'VIEWER' ||
    (user?.role === 'ADMIN' && user?.tempGrant === true),
)

const introDesc = computed(() => {
  if (user?.role === 'VIEWER') {
    return `${DEMO_ACADEMIC_YEAR} 学年全院进度：建档规模、六板块完成情况、退回率与平均审核时长，数据按全院学生统计；查阅员只读，可进入各板块查看学生档案。`
  }
  if (canSeeOverview.value) {
    return `${DEMO_ACADEMIC_YEAR} 学年进度：建档规模、六板块完成情况、退回率与平均审核时长，数据按你的带班范围统计。`
  }
  if (user?.role === 'ADMIN') {
    return '管理员默认无业务数据权限，申请临时授权后可在这里查看看板；当前可浏览六大模块入口。'
  }
  return '从这里进入六大档案模块，按板块填写、提交并查看审核结果。'
})

const overview = ref<DashboardOverview | null>(null)
const loading = ref(false)
const error = ref('')

async function load(): Promise<void> {
  if (!canSeeOverview.value) {
    return
  }
  loading.value = true
  error.value = ''
  try {
    overview.value = await fetchDashboardOverview(DEMO_ACADEMIC_YEAR)
  } catch (e) {
    overview.value = null
    error.value = isApiError(e) ? `${e.message}（${e.code}）` : '看板数据加载失败'
  } finally {
    loading.value = false
  }
}

/** 条形宽度：把「某状态条数 / 该板块建档数」换算成百分比，分母为 0 时不画。 */
function widthOf(part: number, total: number): string {
  if (!total) {
    return '0%'
  }
  return `${Math.round((part / total) * 1000) / 10}%`
}

function rateText(value: number | undefined): string {
  return `${Number(value ?? 0).toFixed(1)}%`
}

/**
 * 平均审核时长：服务端已换算成小时并保留一位小数，这里只补单位。
 *
 * <p>样本量为 0 时没有「平均」可言，显示「—」；若直接显示 0.0，
 * 会被读成「零小时审完」，比没有数字更误导。</p>
 */
function hoursText(value: number | undefined, samples: number | undefined): string {
  if (!samples) {
    return '—'
  }
  return `${Number(value ?? 0).toFixed(1)} 小时`
}

/** 板块完成段 = 已通过 + 已归档；两段同色，因为对「是否完成」它们是同一含义。 */
function doneOf(section: SectionProgress): number {
  return section.approved + section.locked
}

interface Kpi {
  key: string
  label: string
  value: string
  unit: string
  /** 补充说明，例如样本量；无备注时不显示 */
  note?: string
}

const kpis = computed<Kpi[]>(() => {
  const data = overview.value
  if (!data) {
    return []
  }
  // 平均审核时长没有样本时不显示 0.0，避免被读成「零小时审完」
  const hasReviewSample = data.reviewedProfiles > 0
  return [
    { key: 'students', label: '建档学生', value: String(data.studentTotal), unit: '人' },
    { key: 'completed', label: '六板块完成', value: String(data.completedStudents), unit: '人' },
    { key: 'rate', label: '完成率', value: rateText(data.completionRate), unit: '' },
    { key: 'pending', label: '待审核板块', value: String(data.pendingReview), unit: '个' },
    { key: 'returned', label: '待修改板块', value: String(data.returnedProfiles), unit: '个' },
    { key: 'returnedRate', label: '退回率', value: rateText(data.returnedRate), unit: '' },
    {
      key: 'reviewHours',
      label: '平均审核时长',
      value: hasReviewSample ? Number(data.averageReviewHours ?? 0).toFixed(1) : '—',
      unit: hasReviewSample ? '小时' : '',
      note: hasReviewSample ? `样本 ${data.reviewedProfiles} 份` : '',
    },
    { key: 'draft', label: '草稿板块', value: String(data.draftProfiles), unit: '个' },
  ]
})

const classes = computed<ClassProgress[]>(() => overview.value?.classes ?? [])

/**
 * AI 现状总结。
 *
 * <p>只把看板已经算好的聚合数字交给服务端生成叙述，前端不做任何统计；
 * 生成失败不影响看板本身，错误就地展示。</p>
 */
const summary = ref<AiSummary | null>(null)
const summaryLoading = ref(false)
const summaryError = ref('')
const summaryErrorCode = ref('')

async function runSummary(): Promise<void> {
  summaryLoading.value = true
  summaryError.value = ''
  summaryErrorCode.value = ''
  try {
    summary.value = await generateSummary(DEMO_ACADEMIC_YEAR)
  } catch (e) {
    summary.value = null
    if (isApiError(e)) {
      summaryError.value = e.message
      summaryErrorCode.value = e.code
    } else {
      summaryError.value = '生成失败，请稍后重试'
    }
  } finally {
    summaryLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <section class="home">
    <PageHeader title="总览" :desc="introDesc" />
    <template v-if="canSeeOverview">
      <p v-if="loading" class="hint">看板数据加载中…</p>
      <div v-else-if="error" class="alert">
        <div class="alert__head">
          <strong>看板暂不可用</strong>
          <span>{{ error }}</span>
        </div>
        <button type="button" class="alert__retry" @click="load">重试</button>
      </div>

      <template v-else-if="overview">
        <ul class="kpis">
          <li v-for="item in kpis" :key="item.key" class="kpi">
            <span class="kpi__label">{{ item.label }}</span>
            <span class="kpi__value">
              {{ item.value }}<small v-if="item.unit" class="kpi__unit">{{ item.unit }}</small>
            </span>
            <small v-if="item.note" class="kpi__note">{{ item.note }}</small>
          </li>
        </ul>

        <div class="panel">
          <div class="panel__head">
            <h2 class="panel__title">六板块进度</h2>
            <span class="panel__scope">{{ overview.scopeLabel }} · {{ overview.academicYear }}</span>
          </div>
          <ul class="bars">
            <li v-for="section in overview.sections" :key="section.sectionCode" class="bars__row">
              <span class="bars__name">{{ section.sectionName }}</span>
              <span class="bars__track">
                <span
                  v-if="section.draft"
                  class="bars__seg bars__seg--draft"
                  :style="{ width: widthOf(section.draft, section.studentCount) }"
                  :title="`草稿 ${section.draft}`"
                />
                <span
                  v-if="section.returned"
                  class="bars__seg bars__seg--returned"
                  :style="{ width: widthOf(section.returned, section.studentCount) }"
                  :title="`已退回 ${section.returned}`"
                />
                <span
                  v-if="section.submitted"
                  class="bars__seg bars__seg--submitted"
                  :style="{ width: widthOf(section.submitted, section.studentCount) }"
                  :title="`待审核 ${section.submitted}`"
                />
                <span
                  v-if="doneOf(section)"
                  class="bars__seg bars__seg--done"
                  :style="{ width: widthOf(doneOf(section), section.studentCount) }"
                  :title="`已完成 ${doneOf(section)}`"
                />
                <span v-if="!section.studentCount" class="bars__empty">未建档</span>
              </span>
              <span class="bars__value">{{ rateText(section.completionRate) }}</span>
              <span class="bars__count">{{ doneOf(section) }} / {{ section.studentCount }}</span>
            </li>
          </ul>
          <ul class="legend">
            <li class="legend__item"><i class="legend__dot legend__dot--draft" />草稿</li>
            <li class="legend__item"><i class="legend__dot legend__dot--returned" />已退回</li>
            <li class="legend__item"><i class="legend__dot legend__dot--submitted" />待审核</li>
            <li class="legend__item"><i class="legend__dot legend__dot--done" />已完成（通过 / 归档）</li>
          </ul>
        </div>

        <div class="panel">
          <div class="panel__head">
            <h2 class="panel__title">班级进度</h2>
            <span class="panel__scope">完成率分母为有档案学生；退回率与平均时长按板块口径</span>
          </div>
          <p v-if="!classes.length" class="hint">本学年范围内还没有建档数据。</p>
          <ul v-else class="classes">
            <li v-for="row in classes" :key="row.classCode" class="classes__row">
              <div class="classes__main">
                <span class="classes__name">{{ row.className || row.classCode }}</span>
                <span class="classes__track">
                  <span
                    v-if="row.completedStudents"
                    class="classes__seg classes__seg--done"
                    :style="{ width: widthOf(row.completedStudents, row.studentTotal) }"
                    :title="`完成 ${row.completedStudents}`"
                  />
                </span>
                <span class="classes__rate">{{ rateText(row.completionRate) }}</span>
              </div>
              <div class="classes__meta">
                <span>{{ row.completedStudents }} / {{ row.studentTotal }} 人完成</span>
                <span>待审 {{ row.pendingReview }}</span>
                <span>退回率 {{ rateText(row.returnedRate) }}</span>
                <span>
                  平均审核 {{ hoursText(row.averageReviewHours, row.reviewedProfiles) }}
                  <em v-if="row.reviewedProfiles" class="classes__samples">
                    （{{ row.reviewedProfiles }} 份）
                  </em>
                </span>
              </div>
            </li>
          </ul>
        </div>

        <div class="panel">
          <div class="panel__head">
            <h2 class="panel__title">AI 现状总结</h2>
            <span class="panel__scope">基于上方统计数字生成，仅供工作参考</span>
          </div>
          <div class="ai-summary__actions">
            <button type="button" class="ai-summary__button" :disabled="summaryLoading" @click="runSummary">
              {{ summaryLoading ? '生成中…（约 10–30 秒）' : summary ? '重新生成' : '生成现状总结' }}
            </button>
            <span v-if="summary" class="ai-summary__meta">
              {{ summary.scopeLabel }} · {{ summary.academicYear }} · {{ summary.model }} · {{ summary.generatedAt }}
              <span v-if="summary.cached">（缓存）</span>
            </span>
          </div>
          <p v-if="summaryError" class="ai-summary__error">
            {{ summaryError }}<span v-if="summaryErrorCode" class="ai-summary__code">{{ summaryErrorCode }}</span>
          </p>
          <p v-else-if="summaryLoading" class="hint">AI 正在阅读统计数字并撰写总结…</p>
          <pre v-else-if="summary" class="ai-summary__content">{{ summary.content }}</pre>
          <p v-else class="hint">
            按当前数据范围生成 300–500 字的现状总结；数字全部来自上方看板，AI 不会自行计算。
          </p>
        </div>
      </template>
    </template>

    <h2 class="section-title">六个板块入口</h2>
    <ul class="cards">
      <li v-for="(section, index) in SECTIONS" :key="section.code">
        <RouterLink :to="`/sections/${section.code}`" class="card">
          <span class="card__top">
            <span class="card__index">{{ index + 1 }}</span>
            <span class="card__name">{{ section.name }}</span>
          </span>
          <span class="card__summary">{{ section.summary }}</span>
        </RouterLink>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}

/* 指标卡固定四列：8 项正好两排、每排四个，不会出现「7 + 1」这种半行 */
.kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  grid-auto-rows: 1fr;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.kpi {
  display: flex;
  flex-direction: column;
  gap: 6px;
  /* 统一卡片高度：只有「平均审核时长」带样本量备注，其余靠 min-height 对齐 */
  min-height: 96px;
  padding: 14px 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
}

.kpi__label {
  color: var(--color-text-muted);
  font-size: 12px;
}

.kpi__value {
  font-size: 22px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.kpi__unit {
  margin-left: 4px;
  color: var(--color-text-muted);
  font-size: 12px;
  font-weight: 400;
}

.kpi__note {
  color: var(--color-text-muted);
  font-size: 11.5px;
}

.panel {
  margin: 0;
  padding: 16px 18px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
}

.panel__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel__title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.panel__scope {
  color: var(--color-text-muted);
  font-size: 12px;
}

.bars {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.bars__row {
  display: grid;
  grid-template-columns: 84px minmax(0, 1fr) 56px 96px;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
}

.bars__name {
  color: var(--color-text);
}

.bars__track {
  display: flex;
  align-items: center;
  height: 10px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--color-bg);
}

.bars__seg {
  height: 100%;
}

.bars__seg--draft {
  background: #cbd5e1;
}

.bars__seg--returned {
  background: #ef4444;
}

.bars__seg--submitted {
  background: #f59e0b;
}

.bars__seg--done {
  background: #10b981;
}

.bars__empty {
  padding-left: 8px;
  color: var(--color-text-muted);
  font-size: 11.5px;
}

.bars__value {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.bars__count {
  color: var(--color-text-muted);
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.classes {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.classes__row {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.classes__main {
  display: grid;
  grid-template-columns: 84px minmax(0, 1fr) 56px;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
}

.classes__name {
  color: var(--color-text);
}

.classes__track {
  display: flex;
  align-items: center;
  height: 10px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--color-bg);
}

.classes__seg {
  height: 100%;
}

.classes__seg--done {
  background: #10b981;
}

.classes__rate {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

/* 与上方条形左对齐（班级名 84px + 间距 10px），读数不受条形影响 */
.classes__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding-left: 94px;
  color: var(--color-text-muted);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}

.classes__samples {
  font-style: normal;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin: 12px 0 0;
  padding: 0;
  list-style: none;
  color: var(--color-text-muted);
  font-size: 11.5px;
}

.legend__item {
  display: flex;
  align-items: center;
  gap: 5px;
}

.legend__dot {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.legend__dot--draft {
  background: #cbd5e1;
}

.legend__dot--returned {
  background: #ef4444;
}

.legend__dot--submitted {
  background: #f59e0b;
}

.legend__dot--done {
  background: #10b981;
}

.section-title {
  margin: 8px 0 0;
  font-size: 14px;
  font-weight: 600;
}

.alert {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding: 10px 12px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: var(--color-danger-bg);
  color: var(--color-danger);
  font-size: 13px;
}

.alert__head {
  display: flex;
  gap: 8px;
}

.alert__retry {
  align-self: flex-start;
  margin-top: 2px;
  padding: 4px 10px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: #fff;
  color: var(--color-danger);
  font-size: 12.5px;
}

.ai-summary__actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.ai-summary__button {
  padding: 7px 14px;
  border: 1px solid var(--color-primary);
  border-radius: 6px;
  background: var(--color-primary);
  color: #fff;
  font-size: 13px;
}

.ai-summary__button:hover:not(:disabled) {
  border-color: var(--color-primary-dark);
  background: var(--color-primary-dark);
}

.ai-summary__button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.ai-summary__meta {
  color: var(--color-text-muted);
  font-size: 12px;
}

.ai-summary__error {
  margin: 0;
  padding: 8px 10px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: var(--color-danger-bg);
  color: var(--color-danger);
  font-size: 13px;
}

.ai-summary__code {
  margin-left: 6px;
  opacity: 0.7;
  font-size: 12px;
}

.ai-summary__content {
  margin: 0;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-bg);
  color: var(--color-text);
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

/* 六个板块：宽屏一排六张；放不下就两排、每排三张，不再出现 4+2 这种不对称 */
.cards {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  grid-auto-rows: 1fr;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  height: 100%;
  padding: 14px 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  box-shadow: var(--shadow);
  color: inherit;
  transition: border-color 0.15s ease, transform 0.15s ease;
}

.card:hover {
  border-color: #bfdbfe;
  transform: translateY(-1px);
}

.card__top {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.card__index {
  display: grid;
  place-items: center;
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 7px;
  background: #eff6ff;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 600;
}

.card__name {
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.card__summary {
  color: var(--color-text-muted);
  font-size: 12.5px;
  line-height: 1.5;
}

/* 窄屏：两排、每排三张；卡片尺寸与间距仍由网格统一 */
@media (max-width: 1180px) {
  .cards {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 900px) {
  .kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
