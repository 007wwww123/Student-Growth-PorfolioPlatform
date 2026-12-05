<script setup lang="ts">
import { computed, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import {
  downloadResumeDocx,
  generateResume,
  type AiResume,
  type AiResumeBlock,
  type AiResumeSection,
} from '@/api/ai'
import { isApiError } from '@/api/http'
import { DEMO_ACADEMIC_YEAR, currentAcademicYear } from '@/sectionMeta'

/**
 * 我的简历（学生）。
 *
 * <p>简历由服务端聚合本人档案后交给模型改写，前端只负责展示与打印：
 * 不在这里拼字段、不传 studentId——「生成谁的简历」由登录态决定。</p>
 *
 * <p>页面按产品给定的简历样式渲染结构化字段，与 Word 导出共用同一份
 * {@link AiResume.sections}；旧数据没有结构化字段时才回退到纯文本正文。</p>
 */
const YEARS = Array.from(new Set([DEMO_ACADEMIC_YEAR, currentAcademicYear()]))
const academicYear = ref(DEMO_ACADEMIC_YEAR)

const resume = ref<AiResume | null>(null)
const loading = ref(false)
const error = ref('')
const errorCode = ref('')
const exporting = ref(false)
const exportError = ref('')
const exportErrorCode = ref('')

const structured = computed(() => {
  const value = resume.value
  return !!value && ((value.basics?.length ?? 0) > 0 || (value.sections?.length ?? 0) > 0)
})

function hasEntryHead(block: AiResumeBlock): boolean {
  return !!(block.period || block.organization || block.role)
}

function sectionEmpty(section: AiResumeSection): boolean {
  return section.blocks.every(
    (block) => !hasEntryHead(block) && block.lines.every((line) => !line.text.trim()),
  )
}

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
        <div class="resume__sheet">
        <header class="resume__brand">
          <h1 class="resume__title">个人简历</h1>
          <span class="resume__brand-divider" aria-hidden="true"></span>
          <div class="resume__brand-copy">
            <p class="resume__tagline">细心从每一个小细节开始。</p>
            <p class="resume__subtitle">Personal resume</p>
          </div>
        </header>
        <div class="resume__band" aria-hidden="true">
          <span class="resume__band-teal"></span>
          <span class="resume__band-gold"></span>
        </div>

        <template v-if="structured">
          <section class="resume__section">
            <div class="resume__section-head">
              <h2 class="resume__section-title">基本信息</h2>
              <span class="resume__section-line" aria-hidden="true"></span>
            </div>
            <div class="resume__basics">
              <div class="resume__fields">
                <p v-for="(field, index) in resume.basics" :key="`${field.label}-${index}`" class="resume__field">
                  <span v-if="field.label" class="resume__label">{{ field.label }}</span>
                  <span v-if="field.label" class="resume__colon">：</span>
                  <span class="resume__value">{{ field.value }}</span>
                </p>
                <p v-if="!resume.basics?.length" class="resume__pending">（待补充）</p>
              </div>
              <div class="resume__photo" aria-label="证件照占位">
                <span>照 片</span>
                <small>可粘贴证件照</small>
              </div>
            </div>
          </section>

          <p v-if="resume.lead" class="resume__lead">{{ resume.lead }}</p>

          <section v-for="section in resume.sections" :key="section.title" class="resume__section">
            <div class="resume__section-head">
              <h2 class="resume__section-title">{{ section.title }}</h2>
              <span class="resume__section-line" aria-hidden="true"></span>
            </div>
            <div class="resume__section-body">
              <template v-for="(block, blockIndex) in section.blocks" :key="blockIndex">
                <div v-if="hasEntryHead(block)" class="resume__entry-head">
                  <span class="resume__period">{{ block.period }}</span>
                  <span class="resume__org">{{ block.organization }}</span>
                  <span class="resume__role">{{ block.role }}</span>
                </div>
                <p
                  v-for="(line, lineIndex) in block.lines"
                  :key="lineIndex"
                  :class="['resume__line', { 'resume__line--bullet': line.bullet }]"
                >
                  <span v-if="line.bullet" class="resume__bullet" aria-hidden="true">●</span>{{ line.text }}
                </p>
              </template>
              <p v-if="sectionEmpty(section)" class="resume__pending">（待补充）</p>
            </div>
          </section>
        </template>

        <pre v-else class="resume__legacy">{{ resume.content }}</pre>

        <p class="resume__note">
          本页由 AI 依据档案生成，仅供草稿参考；对外投递前请核对事实，并补充照片与联系方式。
        </p>
        </div>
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
}

.resume__paper {
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: #fff;
  box-shadow: var(--shadow);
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

/* 以下是简历纸张样式，尺寸与 Word 导出保持同一视觉口径 */
.resume__sheet {
  padding: 28px 32px 24px;
  color: #3f4a50;
  font-family: 'Microsoft YaHei', 'PingFang SC', 'Hiragino Sans GB', sans-serif;
}

.resume__brand {
  display: flex;
  align-items: flex-end;
  gap: 18px;
}

.resume__title {
  margin: 0;
  color: #4e7281;
  font-size: 40px;
  font-weight: 600;
  line-height: 1.05;
  letter-spacing: 3px;
}

.resume__brand-divider {
  width: 1px;
  min-height: 56px;
  align-self: stretch;
  margin-bottom: 4px;
  background: #4e7281;
  opacity: 0.75;
}

.resume__brand-copy {
  padding-bottom: 4px;
}

.resume__tagline {
  margin: 0 0 2px;
  color: #7a8a93;
  font-size: 12px;
  letter-spacing: 1px;
}

.resume__subtitle {
  margin: 0;
  color: #4e7281;
  font-size: 22px;
  letter-spacing: 3px;
}

.resume__band {
  display: flex;
  height: 8px;
  margin: 12px 0 4px;
}

.resume__band-teal {
  flex: 0 0 66%;
  background: #4e7281;
  clip-path: polygon(0 0, 100% 0, calc(100% - 16px) 100%, 0 100%);
}

.resume__band-gold {
  flex: 1;
  background: #c19f66;
}

.resume__section {
  margin-top: 20px;
}

.resume__section-head {
  display: flex;
  align-items: stretch;
  border-bottom: 2px solid #c19f66;
}

.resume__section-title {
  margin: 0;
  padding: 7px 34px 7px 14px;
  background: #4e7281;
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 2px;
  white-space: nowrap;
  clip-path: polygon(0 0, 100% 0, calc(100% - 13px) 100%, 0 100%);
}

.resume__section-line {
  flex: 1;
}

.resume__basics {
  display: flex;
  align-items: stretch;
  gap: 26px;
  padding: 16px 4px 2px 20px;
}

.resume__fields {
  display: grid;
  flex: 1;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-content: start;
  min-width: 0;
  column-gap: 28px;
  row-gap: 2px;
}

.resume__field {
  display: flex;
  align-items: baseline;
  min-width: 0;
  margin: 0;
  color: #3f4a50;
  font-size: 14px;
  line-height: 2;
}

.resume__label {
  flex: 0 0 4.4em;
  color: #4e5a61;
  text-align: justify;
  text-align-last: justify;
  text-justify: inter-ideograph;
}

.resume__colon {
  flex: none;
  margin-right: 2px;
}

.resume__value {
  font-weight: 600;
  word-break: break-word;
}

.resume__photo {
  display: flex;
  flex: 0 0 112px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 150px;
  border: 1px solid #c9cdd2;
  background: #fbfbfc;
  color: #9aa4aa;
  font-size: 13px;
  letter-spacing: 4px;
}

.resume__photo small {
  font-size: 9px;
  letter-spacing: 0;
}

.resume__lead {
  margin: 14px 0 0;
  padding-left: 20px;
  color: #4e7281;
  font-size: 12.5px;
  letter-spacing: 0.3px;
}

.resume__section-body {
  padding: 12px 4px 0 20px;
}

.resume__entry-head {
  display: grid;
  grid-template-columns: 150px minmax(0, 1fr) minmax(0, 170px);
  gap: 14px;
  align-items: baseline;
  margin: 6px 0 2px;
  font-size: 14px;
  line-height: 1.9;
}

.resume__period {
  color: #4e7281;
  white-space: nowrap;
}

.resume__org,
.resume__role {
  color: #3f4a50;
}

.resume__line {
  margin: 0;
  color: #3f4a50;
  font-size: 13.5px;
  line-height: 1.9;
  word-break: break-word;
}

.resume__line--bullet {
  padding-left: 18px;
  text-indent: -18px;
}

.resume__bullet {
  margin-right: 8px;
  color: #4e7281;
  font-size: 8px;
  vertical-align: 2px;
}

.resume__pending {
  margin: 4px 0;
  color: #a0aab0;
  font-size: 12.5px;
  font-style: italic;
}

.resume__legacy {
  margin: 18px 0 0;
  color: var(--color-text);
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
}

.resume__note {
  margin: 22px 0 0;
  padding-top: 10px;
  border-top: 1px dashed #d9dee1;
  color: #9aa4aa;
  font-size: 10.5px;
  line-height: 1.7;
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

@media (max-width: 720px) {
  .resume__sheet {
    padding: 20px 18px;
  }

  .resume__title {
    font-size: 30px;
  }

  .resume__subtitle {
    font-size: 17px;
  }

  .resume__basics {
    flex-direction: column;
    padding-left: 4px;
  }

  .resume__fields {
    grid-template-columns: 1fr;
  }

  .resume__photo {
    width: 112px;
    min-height: 130px;
    align-self: center;
  }

  .resume__section-body {
    padding-left: 8px;
  }

  .resume__entry-head {
    grid-template-columns: 1fr;
    gap: 0;
  }
}

@media print {
  .resume__toolbar,
  .resume__meta {
    display: none;
  }

  .resume__paper {
    border: none;
    box-shadow: none;
  }

  .resume__sheet {
    padding: 0;
  }
}
</style>
