<script setup lang="ts">
import { computed, ref } from 'vue'
import { createClassExport } from '@/api/classExport'
import { downloadExport } from '@/api/export'
import { isApiError, type ApiError } from '@/api/http'
import PageHeader from '@/components/PageHeader.vue'

/**
 * 班级汇总 Excel。
 *
 * <p>COU 导出本班；手机号/身份证号属敏感列，勾选后导出前弹出确认框，
 * 确定即继续导出，取消则留在本页。导出行为写审计，文件 24 小时内可下载。</p>
 */
const classCode = ref('RJ2401')
const academicYear = ref('2025-2026-1')
const columns = ref<string[]>([
  'studentNo', 'name', 'className', 'gender', 'nation', 'completeness',
  'basic', 'academic', 'interest', 'life', 'career', 'mentor',
])
const exporting = ref(false)
const confirmOpen = ref(false)
const error = ref<ApiError | null>(null)
const message = ref('')

const columnOptions = [
  { key: 'studentNo', label: '学号' },
  { key: 'name', label: '姓名' },
  { key: 'className', label: '班级' },
  { key: 'gender', label: '性别' },
  { key: 'nation', label: '民族' },
  { key: 'phone', label: '手机号（敏感）' },
  { key: 'idCard', label: '身份证号（敏感）' },
  { key: 'completeness', label: '完成度' },
  { key: 'basic', label: '基本信息' },
  { key: 'academic', label: '学业发展' },
  { key: 'interest', label: '兴趣特长' },
  { key: 'life', label: '生活心理' },
  { key: 'career', label: '职业规划' },
  { key: 'mentor', label: '导师寄语' },
]

const sensitiveKeys = ['phone', 'idCard']
const sensitiveSelected = computed(() => columns.value.some((key) => sensitiveKeys.includes(key)))
const sensitiveLabels = computed(() =>
  columnOptions
    .filter((item) => sensitiveKeys.includes(item.key) && columns.value.includes(item.key))
    .map((item) => item.label.replace('（敏感）', ''))
    .join('、'),
)

function onExport(): void {
  if (exporting.value) {
    return
  }
  if (sensitiveSelected.value) {
    confirmOpen.value = true
    return
  }
  void runExport()
}

function cancelConfirm(): void {
  confirmOpen.value = false
}

async function runExport(): Promise<void> {
  confirmOpen.value = false
  exporting.value = true
  error.value = null
  message.value = ''
  try {
    const task = await createClassExport({
      classCode: classCode.value.trim(),
      academicYear: academicYear.value,
      columns: columns.value,
    })
    await downloadExport(task.id, task.fileName)
    message.value = 'Excel 已生成并开始下载（24 小时内有效）'
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <section class="admin">
    <PageHeader
      title="班级汇总 Excel"
      desc="按列导出本班学生；勾选手机号、身份证号时会二次确认，完整明文请妥善保管。"
    />

    <p v-if="error" class="banner banner--error">{{ error.message }}（{{ error.code }}）</p>
    <p v-if="message" class="banner">{{ message }}</p>

    <section class="card">
      <h3>导出设置</h3>
      <div class="form">
        <label>班级 <input v-model="classCode" placeholder="班级编码，如 RJ2401" /></label>
        <label>学年 <input v-model="academicYear" /></label>
      </div>
      <div class="columns">
        <label v-for="item in columnOptions" :key="item.key" class="check">
          <input v-model="columns" type="checkbox" :value="item.key" />
          {{ item.label }}
        </label>
      </div>
      <div v-if="sensitiveSelected" class="sensitive">
        <p class="muted">
          已选择敏感列（{{ sensitiveLabels }}）。点击“导出 Excel”后会先弹出确认框，确认后才生成包含完整明文的文件。
        </p>
      </div>
      <div class="actions">
        <button class="btn" :disabled="exporting" @click="onExport">
          {{ exporting ? '生成中…' : '导出 Excel' }}
        </button>
      </div>
    </section>

    <div v-if="confirmOpen" class="confirm" role="dialog" aria-modal="true" aria-labelledby="sensitive-confirm-title">
      <div class="confirm__mask" @click="cancelConfirm" />
      <div class="confirm__panel">
        <h3 id="sensitive-confirm-title" class="confirm__title">确认导出敏感信息？</h3>
        <p class="confirm__desc">
          本次导出包含 <strong>{{ sensitiveLabels }}</strong> 的完整明文。文件仅限内部使用，请妥善保管，不要转发到无关人员。
        </p>
        <div class="confirm__actions">
          <button type="button" class="btn btn--ghost" @click="cancelConfirm">取消</button>
          <button type="button" class="btn" @click="runExport">确定导出</button>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
/* 内边距交给公共框架，页头才能与其他页面在同一位置起排 */
.admin { display: grid; gap: 16px; }
.muted { margin: 0; color: var(--color-text-muted); font-size: 13px; }
.card { background: var(--color-surface); border-radius: var(--radius); box-shadow: var(--shadow); padding: 18px; }
.card h3 { margin: 0 0 10px; font-size: 15px; }
.form { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; }
.form label { display: flex; align-items: center; gap: 6px; font-size: 13px; }
input { height: 32px; padding: 0 10px; border: 1px solid var(--color-border); border-radius: 6px; font-size: 13px; }
.columns { display: flex; flex-wrap: wrap; gap: 8px 14px; margin-bottom: 12px; }
.check { display: flex; align-items: center; gap: 4px; font-size: 13px; }
.sensitive { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 10px; background: var(--color-warning-bg); border-radius: 6px; margin-bottom: 12px; }
.actions { display: flex; gap: 8px; }
.btn { height: 32px; padding: 0 12px; border: none; border-radius: 6px; background: var(--color-primary); color: #fff; cursor: pointer; font-size: 13px; }
.btn:disabled { opacity: 0.5; cursor: not-allowed; }
.btn--ghost { background: #fff; color: var(--color-text); border: 1px solid var(--color-border); }
.banner { margin: 0; padding: 10px 12px; border-radius: 6px; background: var(--color-surface); font-size: 13px; }
.banner--error { background: var(--color-danger-bg); color: var(--color-danger); }
.confirm { position: fixed; inset: 0; z-index: 40; display: grid; place-items: center; }
.confirm__mask { position: absolute; inset: 0; background: rgba(0, 0, 0, 0.38); }
.confirm__panel { position: relative; width: min(420px, calc(100vw - 40px)); background: var(--color-surface); border-radius: var(--radius); box-shadow: var(--shadow); padding: 20px; }
.confirm__title { margin: 0 0 10px; font-size: 16px; }
.confirm__desc { margin: 0 0 18px; font-size: 13px; line-height: 1.7; color: var(--color-text-muted); }
.confirm__desc strong { color: var(--color-text); }
.confirm__actions { display: flex; justify-content: flex-end; gap: 8px; }
</style>
