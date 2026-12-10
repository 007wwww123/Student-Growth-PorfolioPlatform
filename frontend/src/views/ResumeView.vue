<script setup lang="ts">
import { ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import ResumePaper from '@/components/ResumePaper.vue'
import { downloadResumeDocx, generateResume, type AiResume } from '@/api/ai'
import { isApiError } from '@/api/http'
import { DEMO_ACADEMIC_YEAR, currentAcademicYear } from '@/sectionMeta'

/**
 * 我的简历（学生）。
 *
 * <p>简历由服务端聚合本人档案后交给模型改写，前端只负责展示与导出：
 * 不在这里拼字段、不传 studentId——「生成谁的简历」由登录态决定。</p>
 *
 * <p>纸张预览统一交给 {@link ResumePaper}，尺寸与 Word 渲染器对齐；
 * 本页只保留学年选择、生成/导出按钮和平台上下文。</p>
 */
const YEARS = Array.from(new Set([DEMO_ACADEMIC_YEAR, currentAcademicYear()]))
const academicYear = ref(currentAcademicYear())

const resume = ref<AiResume | null>(null)
const loading = ref(false)
const error = ref('')
const errorCode = ref('')
const exporting = ref(false)
const exportError = ref('')
const exportErrorCode = ref('')

async function generate(): Promise<void> {
  loading.value = true
  error.value = ''
  errorCode.value = ''
  exportError.value = ''
  exportErrorCode.value = ''
  try {
    resume.value = await generateResume(academicYear.value)
  } catch (e) {
    resume.value = null
    if (isApiError(e)) {
      error.value = e.message
      errorCode.value = e.code
    } else {
      error.value = '生成失败，请稍后重试'
    }
  } finally {
    loading.value = false
  }
}

/** 导出 Word：服务端复用同一条生成链路，命中缓存时不会重复调用模型。 */
async function exportWord(): Promise<void> {
  if (exporting.value) {
    return
  }
  exporting.value = true
  exportError.value = ''
  exportErrorCode.value = ''
  try {
    await downloadResumeDocx(academicYear.value)
  } catch (e) {
    if (isApiError(e)) {
      exportError.value = e.message
      exportErrorCode.value = e.code
    } else {
      exportError.value = '导出失败，请稍后重试'
    }
  } finally {
    exporting.value = false
  }
}

function onYearChange(): void {
  resume.value = null
  error.value = ''
  errorCode.value = ''
  exportError.value = ''
  exportErrorCode.value = ''
}
</script>

<template>
  <section class="resume">
    <PageHeader
      title="我的简历"
      desc="依据本人成长档案生成简历草稿，可导出 Word 文档继续编辑。AI 只改写已填写内容，不会补造经历；投递前请逐条核对。"
    />

    <div class="resume__toolbar">
      <label class="resume__field">
        <span>学年</span>
        <select v-model="academicYear" class="resume__select" :disabled="loading" @change="onYearChange">
          <option v-for="year in YEARS" :key="year" :value="year">{{ year }}</option>
        </select>
      </label>
      <button type="button" class="resume__generate" :disabled="loading" @click="generate">
        {{ loading ? '生成中…（约 10–30 秒）' : resume ? '重新生成' : '生成简历' }}
      </button>
      <button type="button" class="resume__export" :disabled="exporting" @click="exportWord">
        {{ exporting ? '导出中…' : '导出 Word 文档' }}
      </button>
    </div>

    <p v-if="exportError" class="resume__error">
      {{ exportError }}<span v-if="exportErrorCode" class="resume__code">{{ exportErrorCode }}</span>
    </p>

    <p v-if="error" class="resume__error">
      {{ error }}<span v-if="errorCode" class="resume__code">{{ errorCode }}</span>
    </p>

    <p v-else-if="loading" class="resume__hint">
      正在读取本人在 {{ academicYear }} 学年的档案并生成简历，请勿关闭页面。
    </p>

    <div v-else-if="resume" class="resume__result">
      <div class="resume__meta">
        <span>{{ resume.academicYear }} 学年</span>
        <span>模型 {{ resume.model }}</span>
        <span>生成于 {{ resume.generatedAt }}</span>
        <span v-if="resume.cached" class="resume__cached">缓存结果（档案未变）</span>
      </div>

      <article class="resume__paper">
        <ResumePaper :resume="resume" />
      </article>
    </div>

    <div v-else class="resume__empty">
      <p>尚未生成简历。</p>
      <p class="resume__empty-hint">
        请先完善「学业发展」「兴趣特长」「职业规划」等板块，再点击「生成简历」；档案内容越完整，结果越具体。
      </p>
    </div>
  </section>
</template>

<style scoped>
.resume {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-width: 900px;
}

.resume__toolbar {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  flex-wrap: wrap;
}

.resume__field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--color-text-muted);
  font-size: 12.5px;
}

.resume__select {
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-text);
}

.resume__generate,
.resume__export {
  padding: 8px 16px;
  border: 1px solid var(--color-primary);
  border-radius: 6px;
  font-size: 13.5px;
}

.resume__generate {
  background: var(--color-primary);
  color: #fff;
}

.resume__generate:hover:not(:disabled) {
  border-color: var(--color-primary-dark);
  background: var(--color-primary-dark);
}

.resume__export {
  background: #fff;
  color: var(--color-primary);
}

.resume__export:hover:not(:disabled) {
  background: #eff6ff;
}

.resume__generate:disabled,
.resume__export:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.resume__hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}

.resume__error {
  margin: 0;
  padding: 8px 10px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: var(--color-danger-bg);
  color: var(--color-danger);
  font-size: 13px;
}

.resume__code {
  margin-left: 6px;
  opacity: 0.7;
  font-size: 12px;
}

.resume__result {
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
}

.resume__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  padding: 0 4px;
  color: var(--color-text-muted);
  font-size: 12px;
}

.resume__cached {
  color: #047857;
}

/* A4 纸面：尺寸与 ResumePaper / Word 导出保持一致 */
.resume__paper {
  width: 210mm;
  min-height: 297mm;
  background: #fff;
  box-shadow: 0 12px 32px rgb(15 23 42 / 12%);
}

.resume__empty {
  padding: 18px;
  border: 1px dashed var(--color-border);
  border-radius: var(--radius);
  color: var(--color-text-muted);
  font-size: 13px;
}

.resume__empty p {
  margin: 0 0 6px;
}

.resume__empty-hint {
  font-size: 12.5px;
}

/* 小屏按比例缩小 A4 纸，避免只能横向滚动；新版 Firefox 也支持 zoom */
@media (max-width: 860px) {
  .resume__paper {
    zoom: 0.8;
  }
}

@media (max-width: 700px) {
  .resume__paper {
    zoom: 0.62;
  }
}

@media (max-width: 560px) {
  .resume__paper {
    zoom: 0.46;
  }
}

@media print {
  .resume__toolbar,
  .resume__meta {
    display: none;
  }

  .resume__result {
    overflow: visible;
    padding: 0;
  }

  .resume__paper {
    width: auto;
    min-height: 0;
    box-shadow: none;
    zoom: 1;
  }
}
</style>
