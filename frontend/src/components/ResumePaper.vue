<script setup lang="ts">
import { computed } from 'vue'
import type { AiResume, AiResumeBlock, AiResumeSection } from '@/api/ai'

/**
 * 简历纸张预览。
 *
 * <p>版式尺寸直接对齐后端 {@code ResumeDocxRenderer}：A4 210×297mm、页边距 10/16mm、
 * 正文宽 178mm；标题 28pt、段名 12pt、正文 10.5pt、页脚 8pt；主色 #4E7281、金色 #C19F66。
 * 改动这里时请同步调整 Word 渲染器，避免网页与导出再次分叉。</p>
 */
const props = defineProps<{ resume: AiResume }>()

const structured = computed(
  () => (props.resume.basics?.length ?? 0) > 0 || (props.resume.sections?.length ?? 0) > 0,
)

function formatLabel(label: string): string {
  const value = label.replace(/[\s\u3000]/g, '')
  return value.length === 2 ? `${value[0]}\u3000${value[1]}` : value
}

function hasEntryHead(block: AiResumeBlock): boolean {
  return !!(block.period || block.organization || block.role)
}

function sectionEmpty(section: AiResumeSection): boolean {
  return section.blocks.every(
    (block) => !hasEntryHead(block) && block.lines.every((line) => !line.text.trim()),
  )
}
</script>

<template>
  <div class="resume__sheet">
    <header class="resume__brand">
      <h1 class="resume__title">个人简历</h1>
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
              <span v-if="field.label" class="resume__label">{{ formatLabel(field.label) }}</span>
              <span v-if="field.label" class="resume__colon">：</span>
              <span class="resume__value">{{ field.value }}</span>
            </p>
            <p v-if="!resume.basics?.length" class="resume__pending">（待补充）</p>
          </div>
          <div class="resume__photo" aria-label="证件照占位">
            <span>照　片</span>
            <small>（可粘贴证件照）</small>
          </div>
        </div>
      </section>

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
      本文件由 AI 依据学生成长档案生成，仅供草稿参考；对外投递前请核对事实，并补充照片与联系方式。
    </p>
  </div>
</template>

<style scoped>
/* 以下尺寸与 ResumeDocxRenderer 的 twips 值一一对应：1mm ≈ 56.7 twips，正文宽 178mm */
.resume__sheet {
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  width: 210mm;
  min-height: 297mm;
  padding: 10mm 16mm;
  background: #fff;
  color: #3f4a50;
  font-family: 'Microsoft YaHei', 'PingFang SC', 'Hiragino Sans GB', sans-serif;
}

.resume__brand {
  display: grid;
  grid-template-columns: 63.5mm 1fr;
  align-items: stretch;
  min-height: 27.5mm;
}

.resume__title {
  align-self: center;
  margin: 0;
  color: #4e7281;
  font-size: 28pt;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: 0;
}

.resume__brand-copy {
  align-self: end;
  box-sizing: border-box;
  padding: 4.6mm 0 0.7mm 4.2mm;
  border-left: 0.44mm solid #4e7281;
}

.resume__tagline {
  margin: 0 0 0.35mm;
  color: #8a969c;
  font-size: 8.5pt;
  line-height: 1.3;
}

.resume__subtitle {
  margin: 0;
  color: #4e7281;
  font-size: 16pt;
  line-height: 1.3;
  letter-spacing: 2pt;
}

.resume__band {
  display: flex;
  height: 5.3mm;
  margin-bottom: 7.7mm;
}

.resume__band-teal {
  flex: 0 0 66%;
  background: #4e7281;
}

.resume__band-gold {
  flex: 1;
  background: #c19f66;
}

.resume__section {
  margin: 0;
}

.resume__section + .resume__section {
  margin-top: 8mm;
}

/* 基本信息与第一个内容段之间由 .resume__basics 的下边距提供间距 */
.resume__section:first-of-type + .resume__section {
  margin-top: 0;
}

.resume__section-head {
  display: grid;
  grid-template-columns: 52.9mm 1fr;
  align-items: stretch;
  min-height: 7.9mm;
}

.resume__section-title {
  display: flex;
  align-items: center;
  box-sizing: border-box;
  min-height: 7.9mm;
  margin: 0;
  padding: 0.5mm 3.5mm 0.5mm 0;
  background: #4e7281;
  color: #fff;
  font-size: 12pt;
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: 0;
}

.resume__section-line {
  border-bottom: 1.5pt solid #c19f66;
}

.resume__basics {
  display: grid;
  grid-template-columns: 128.6mm 49.4mm;
  min-height: 31.75mm;
  margin: 5mm 0 2.3mm;
}

.resume__fields {
  box-sizing: border-box;
  display: grid;
  grid-template-columns: 74.1mm minmax(0, 1fr);
  align-content: start;
  min-width: 0;
  padding: 1.06mm 3.5mm 0.71mm 0;
}

.resume__field {
  display: flex;
  align-items: baseline;
  min-width: 0;
  margin: 0 0 3.6mm;
  color: #3f4a50;
  font-size: 10.5pt;
  line-height: 1.65;
}

.resume__label {
  flex: none;
  color: #4e5a61;
}

.resume__colon {
  flex: none;
}

.resume__value {
  min-width: 0;
  font-weight: 400;
  word-break: break-word;
}

.resume__photo {
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.7mm;
  width: 49.4mm;
  min-height: 31.75mm;
  border: 1pt solid #d9dee1;
  background: #fff;
  color: #8a969c;
  font-size: 10pt;
  letter-spacing: 1.5pt;
}

.resume__photo small {
  font-size: 8pt;
  letter-spacing: 0;
}

.resume__section-body {
  padding: 0;
}

.resume__entry-head {
  display: grid;
  grid-template-columns: 43.4mm 71.6mm minmax(0, 1fr);
  margin: 2mm 0 0.5mm 2.1mm;
  color: #3f4a50;
  font-size: 10.5pt;
  line-height: 1.65;
}

.resume__period {
  color: #4e7281;
  white-space: nowrap;
}

.resume__org,
.resume__role {
  min-width: 0;
  word-break: break-word;
}

.resume__line {
  margin: 0;
  padding-left: 2.1mm;
  color: #3f4a50;
  font-size: 10.5pt;
  line-height: 1.95;
  word-break: break-word;
}

.resume__line--bullet {
  padding-left: 7.4mm;
  text-indent: -5.3mm;
}

.resume__bullet {
  display: inline-block;
  width: 5.3mm;
  color: #4e7281;
  font-size: 7pt;
  text-indent: 0;
}

.resume__pending {
  margin: 0.35mm 0;
  color: #8a969c;
  font-size: 10pt;
  font-style: italic;
  line-height: 1.95;
}

.resume__legacy {
  margin: 0;
  padding-left: 2.1mm;
  color: #3f4a50;
  font-family: inherit;
  font-size: 10.5pt;
  line-height: 1.95;
  white-space: pre-wrap;
  word-break: break-word;
}

.resume__note {
  margin: auto 0 0;
  padding-top: 2.82mm;
  color: #8a969c;
  font-size: 8pt;
  font-style: italic;
  line-height: 1.2;
  text-align: center;
}

@media print {
  .resume__sheet {
    width: auto;
    min-height: 0;
    padding: 0;
  }
}
</style>
