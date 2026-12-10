<script setup lang="ts">
/**
 * 生活心理：资助填报与认定（辅导员审核期使用）。
 *
 * <p>普通保存入口在「已提交」状态下会拒绝写字段，因此这里单独调用审核期修正接口：
 * 只允许改资助来源与认定结论，修正、认定、审核状态流转由后端在同一事务完成。</p>
 *
 * <p>认定结论是独立字段，不根据资助来源自动推导：学生没选来源时辅导员仍可认定「需资助」；
 * 学生选了助学贷款但辅导员尚未认定时，页面仍显示「待判断」。</p>
 */
import { computed, ref, watch } from 'vue'
import { isApiError, type ApiError } from '@/api/http'
import { reviewLifeSection } from '@/api/sections'
import type { IdValue, SectionVO } from '@/api/types'
import { getUser } from '@/auth/session'

const props = withDefaults(
  defineProps<{
    section: SectionVO
    /** 雪花 ID 由后端序列化为字符串，这里必须按 IdValue 收，转 number 会丢低位。 */
    studentId: IdValue
    academicYear: string
    /** 是否显示「修正并通过 / 修正并退回」；板块页只保存修正，审核详情页才做结论 */
    allowDecision?: boolean
  }>(),
  { allowDecision: false },
)

const emit = defineEmits<{ updated: [] }>()

const DEFAULT_SOURCES = [
  { value: '助学贷款', label: '助学贷款' },
  { value: '助学金', label: '助学金' },
  { value: '勤工俭学', label: '勤工俭学' },
]

const DEFAULT_NEEDS = [
  { value: 'PENDING', label: '待判断' },
  { value: 'NEED', label: '需资助' },
  { value: 'NO_NEED', label: '无需资助' },
]

const metaOf = (key: string) => props.section.fieldMeta?.find((item) => item.key === key)

const sourceOptions = computed(() => {
  const options = metaOf('aidSource')?.options?.filter((item) => !item.disabled)
  return options && options.length > 0 ? options : DEFAULT_SOURCES
})

const needOptions = computed(() => metaOf('aidNeed')?.options ?? DEFAULT_NEEDS)

const econText = computed(() => {
  const raw = props.section.fields?.econSelf
  if (raw == null || raw === '') {
    return '未填写'
  }
  const meta = metaOf('econSelf')
  return meta?.options?.find((item) => item.value === String(raw))?.label ?? String(raw)
})

const aidSource = ref<string[]>([])
const aidNeed = ref('PENDING')
const comment = ref('')
const rejectReason = ref('')
const showReject = ref(false)
const saving = ref(false)
const error = ref<ApiError | null>(null)
const notice = ref('')

/** 只有本班辅导员在「已提交待审」时才允许修正；通过/归档/草稿都不走这条通道。 */
const isCounselor = getUser()?.role === 'COU'
const canCorrect = computed(() => isCounselor && props.section.status === 'SUBMITTED')

function reset(): void {
  const raw = props.section.fields?.aidSource
  aidSource.value = Array.isArray(raw) ? raw.map((item) => String(item)) : []
  const need = props.section.fields?.aidNeed
  aidNeed.value = need == null || need === '' ? 'PENDING' : String(need)
  comment.value = ''
  rejectReason.value = ''
  showReject.value = false
  error.value = null
}

watch(() => props.section, reset, { immediate: true, deep: true })

function toggleSource(value: string, event: Event): void {
  const checked = (event.target as HTMLInputElement).checked
  const next = aidSource.value.filter((item) => item !== value)
  if (checked) {
    next.push(value)
  }
  aidSource.value = next
}

function needLabel(value: string): string {
  return needOptions.value.find((item) => item.value === value)?.label ?? value
}

const needHint = computed(() => {
  if (aidNeed.value === 'NEED') {
    return '认定「需资助」后，即使学生尚未填写资助来源，也可完成认定。'
  }
  if (aidNeed.value === 'NO_NEED') {
    return '认定「无需资助」；学生自评与来源仍保留为判断依据。'
  }
  return '待判断：请结合学生自评与资助来源作出结论。'
})

async function onSave(decision?: 'APPROVE' | 'REJECT'): Promise<void> {
  error.value = null
  notice.value = ''
  if (decision === 'REJECT' && rejectReason.value.trim().length < 10) {
    notice.value = '退回理由不少于 10 字'
    return
  }
  saving.value = true
  try {
    await reviewLifeSection(props.studentId, {
      academicYear: props.academicYear,
      fields: { aidSource: aidSource.value, aidNeed: aidNeed.value },
      decision,
      comment: decision === 'APPROVE' ? comment.value.trim() || undefined : undefined,
      reason: decision === 'REJECT' ? rejectReason.value.trim() : undefined,
    })
    notice.value = decision === 'APPROVE'
      ? '已修正并通过'
      : decision === 'REJECT'
        ? '已修正并退回，理由已回传学生端'
        : '修正已保存'
    showReject.value = false
    rejectReason.value = ''
    emit('updated')
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    saving.value = false
  }
}

/** 当前已选来源的展示文案；历史值不在新选项里也照常显示。 */
const sourceText = computed(() => aidSource.value.length > 0
  ? aidSource.value.join('、')
  : '未填写（允许留空）')
</script>

<template>
  <section class="aid-review">
    <header class="aid-review__head">
      <div>
        <h3 class="aid-review__title">资助填报与认定</h3>
        <p class="aid-review__hint">
          学生经济状况自评：<strong>{{ econText }}</strong>。资助来源允许留空；
          认定结论由辅导员填写，待判断单独显示。
        </p>
      </div>
      <span class="aid-review__badge" :class="{ 'aid-review__badge--pending': aidNeed === 'PENDING' }">
        {{ canCorrect ? '审核中可修正' : needLabel(aidNeed) }}
      </span>
    </header>

    <div class="aid-review__row">
      <span class="aid-review__label">资助来源</span>
      <div v-if="canCorrect" class="aid-review__checks">
        <label v-for="option in sourceOptions" :key="option.value">
          <input
            type="checkbox"
            :checked="aidSource.includes(option.value)"
            :disabled="saving"
            @change="toggleSource(option.value, $event)"
          />
          {{ option.label }}
        </label>
      </div>
      <span v-else class="aid-review__value">{{ sourceText }}</span>
    </div>

    <div class="aid-review__row">
      <span class="aid-review__label">认定结论</span>
      <select v-if="canCorrect" v-model="aidNeed" class="aid-review__select" :disabled="saving">
        <option v-for="option in needOptions" :key="option.value" :value="option.value">
          {{ option.label }}
        </option>
      </select>
      <span v-else class="aid-review__value" :class="{ 'aid-review__value--pending': aidNeed === 'PENDING' }">
        {{ needLabel(aidNeed) }}
      </span>
      <span class="aid-review__hint aid-review__hint--inline">{{ needHint }}</span>
    </div>

    <p v-if="error" class="aid-review__alert aid-review__alert--error">
      {{ error.message }}（{{ error.code }}）
    </p>
    <p v-if="notice" class="aid-review__alert aid-review__alert--ok">{{ notice }}</p>

    <div v-if="canCorrect" class="aid-review__actions">
      <button type="button" class="aid-review__btn" :disabled="saving" @click="onSave()">
        {{ saving ? '保存中…' : '保存修正' }}
      </button>
      <template v-if="allowDecision">
        <input
          v-model="comment"
          class="aid-review__input"
          placeholder="审核意见（可空）"
          :disabled="saving"
        />
        <button type="button" class="aid-review__btn aid-review__btn--primary" :disabled="saving" @click="onSave('APPROVE')">
          修正并通过
        </button>
        <button type="button" class="aid-review__btn aid-review__btn--ghost" :disabled="saving" @click="showReject = !showReject">
          修正并退回
        </button>
      </template>
    </div>

    <div v-if="canCorrect && allowDecision && showReject" class="aid-review__reject">
      <textarea
        v-model="rejectReason"
        rows="3"
        maxlength="255"
        placeholder="退回理由不少于 10 字，学生可见"
        :disabled="saving"
      />
      <div class="aid-review__actions">
        <button type="button" class="aid-review__btn aid-review__btn--danger" :disabled="saving" @click="onSave('REJECT')">
          {{ saving ? '提交中…' : '确认退回' }}
        </button>
        <button type="button" class="aid-review__btn" :disabled="saving" @click="showReject = false">取消</button>
      </div>
    </div>

    <p v-if="!canCorrect" class="aid-review__hint">
      只有学生提交后的待审状态可以修正与认定；当前仅展示已有结论。
    </p>
  </section>
</template>

<style scoped>
.aid-review {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px 18px;
  border: 1px solid #dbeafe;
  border-radius: var(--radius);
  background: #f8fbff;
}
.aid-review__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.aid-review__title {
  margin: 0 0 4px;
  font-size: 15px;
}
.aid-review__hint {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.6;
}
.aid-review__hint--inline {
  margin-left: 10px;
}
.aid-review__badge {
  flex: none;
  padding: 2px 9px;
  border: 1px solid #bfdbfe;
  border-radius: 999px;
  background: #eff6ff;
  color: #1d4ed8;
  font-size: 12px;
}
.aid-review__badge--pending {
  border-color: #fde68a;
  background: #fffbeb;
  color: #92400e;
}
.aid-review__row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  font-size: 13px;
}
.aid-review__label {
  min-width: 64px;
  color: var(--color-text-muted);
}
.aid-review__checks {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.aid-review__checks label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.aid-review__value {
  color: var(--color-text);
}
.aid-review__value--pending {
  color: #92400e;
  font-weight: 600;
}
.aid-review__select,
.aid-review__input,
.aid-review__reject textarea {
  padding: 6px 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  font: inherit;
  font-size: 13px;
}
.aid-review__input {
  min-width: 180px;
}
.aid-review__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.aid-review__btn {
  padding: 6px 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-text);
  font-size: 13px;
  cursor: pointer;
}
.aid-review__btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.aid-review__btn--primary {
  border-color: var(--color-primary);
  background: var(--color-primary);
  color: #fff;
}
.aid-review__btn--danger {
  border-color: var(--color-danger);
  background: var(--color-danger);
  color: #fff;
}
.aid-review__btn--ghost {
  color: var(--color-danger);
  border-color: #fecaca;
}
.aid-review__reject {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border: 1px solid #fecaca;
  border-radius: 6px;
  background: var(--color-danger-bg);
}
.aid-review__reject textarea {
  width: 100%;
  box-sizing: border-box;
}
.aid-review__alert {
  margin: 0;
  padding: 7px 10px;
  border-radius: 6px;
  font-size: 12px;
}
.aid-review__alert--error {
  background: var(--color-danger-bg);
  color: var(--color-danger);
}
.aid-review__alert--ok {
  background: var(--color-success-bg);
  color: var(--color-success);
}
</style>
