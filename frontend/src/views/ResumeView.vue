<script setup lang="ts">
import { ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import { generateResume, type AiResume } from '@/api/ai'
import { isApiError } from '@/api/http'
import { DEMO_ACADEMIC_YEAR, currentAcademicYear } from '@/sectionMeta'

/**
 * 我的简历（学生）。
 *
 * <p>简历由服务端聚合本人档案后交给模型改写，前端只负责展示与打印：
 * 不在这里拼字段、不传 studentId——「生成谁的简历」由登录态决定。</p>
 *
 * <p>展示用 {@code white-space: pre-wrap} 直接渲染纯文本，不引 Markdown 解析器：
 * 提示词已要求模型输出纯文本，打印时也更可控。</p>
 */
const YEARS = Array.from(new Set([DEMO_ACADEMIC_YEAR, currentAcademicYear()]))
const academicYear = ref(DEMO_ACADEMIC_YEAR)

const resume = ref<AiResume | null>(null)
const loading = ref(false)
const error = ref('')
const errorCode = ref('')

async function generate(): Promise<void> {
  loading.value = true
  error.value = ''
  errorCode.value = ''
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

function onYearChange(): void {
  resume.value = null
  error.value = ''
  errorCode.value = ''
}

function printResume(): void {
  window.print()
}
</script>

<template>
  <section class="resume">
    <PageHeader
      title="我的简历"
      desc="依据本人成长档案生成简历草稿。AI 只改写已填写内容，不会补造经历；投递前请逐条核对。"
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
      <button type="button" class="resume__print" :disabled="!resume" @click="printResume">
        打印 / 导出 PDF
      </button>
    </div>

    <p v-if="error" class="resume__error">
      {{ error }}<span v-if="errorCode" class="resume__code">{{ errorCode }}</span>
    </p>

    <p v-else-if="loading" class="resume__hint">
      正在读取本人在 {{ academicYear }} 学年的档案并生成简历，请勿关闭页面。
    </p>

    <article v-else-if="resume" class="resume__paper">
      <header class="resume__meta">
        <span>{{ resume.academicYear }} 学年</span>
        <span>模型 {{ resume.model }}</span>
        <span>生成于 {{ resume.generatedAt }}</span>
        <span v-if="resume.cached" class="resume__cached">缓存结果（档案未变）</span>
      </header>
      <pre class="resume__content">{{ resume.content }}</pre>
      <p class="resume__note">本页由 AI 依据档案生成，仅供草稿参考；对外投递前请核对事实并补充联系方式。</p>
    </article>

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
  max-width: 860px;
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
.resume__print {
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

.resume__print {
  background: #fff;
  color: var(--color-primary);
}

.resume__print:hover:not(:disabled) {
  background: #eff6ff;
}

.resume__generate:disabled,
.resume__print:disabled {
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

.resume__paper {
  padding: 22px 26px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: #fff;
  box-shadow: var(--shadow);
}

.resume__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 14px;
  margin-bottom: 14px;
  padding-bottom: 10px;
  border-bottom: 1px dashed var(--color-border);
  color: var(--color-text-muted);
  font-size: 12px;
}

.resume__cached {
  color: #047857;
}

.resume__content {
  margin: 0;
  color: var(--color-text);
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.75;
  white-space: pre-wrap;
  word-break: break-word;
}

.resume__note {
  margin: 16px 0 0;
  padding-top: 10px;
  border-top: 1px dashed var(--color-border);
  color: var(--color-text-muted);
  font-size: 11.5px;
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

/* 打印时只留简历正文：隐藏固定菜单、顶栏与操作区，去掉纸张边框 */
@media print {
  :global(.topbar),
  :global(.side) {
    display: none;
  }

  :global(.app__main) {
    margin: 0;
    padding: 0;
  }

  .resume {
    max-width: none;
  }

  .resume__toolbar,
  .resume__error,
  .resume__hint {
    display: none;
  }

  .resume__paper {
    padding: 0;
    border: none;
    box-shadow: none;
  }
}
</style>
