<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { isApiError, type ApiError } from '@/api/http'
import { fetchStudentOptions } from '@/api/students'
import type { IdValue, StudentOption } from '@/api/types'
import { getUser } from '@/auth/session'
import { useStudentScope, type ScopedStudent } from '@/auth/studentScope'

/**
 * 辅导员/管理员的「当前学生档案」选择条。
 *
 * <p>六大板块页顶部的唯一入口：选择后各板块只加载该学生的内容，切换学生时
 * 板块页监听到 {@code selected} 变化会重新拉取，避免出现「页头是 A、内容是 B」。</p>
 *
 * <p>候选清单来自服务端 {@code GET /students/options}，数据范围由服务端收口
 * （辅导员只看带班），前端只负责展示与筛选。清单加载后会把「已不在清单里」的选择清掉：
 * 学生转班、毕业或权限被收回时，不能靠上一次的 sessionStorage 继续查看。</p>
 */
const { selected, select, clear } = useStudentScope()

/** 查阅员：全院学生，提示语与筛选入口与辅导员不同。 */
const isViewer = computed(() => getUser()?.role === 'VIEWER')

const options = ref<StudentOption[]>([])
const loading = ref(false)
const error = ref<ApiError | null>(null)
/** 姓名/学号筛选：清单一次取回后在前端过滤，避免每敲一个字就打一次接口。 */
const keyword = ref('')
/**
 * 下拉的受控值；真正的状态在 scoped student 里，这里只是回显。
 *
 * <p>原生 select 的 value 一律是字符串，而雪花 ID 在接口里也可能是字符串；
 * 统一按字符串存、按字符串比较，避免 19 位 ID 被隐式 Number() 截断后选错人。</p>
 */
const pickedId = ref<string>(selected.value?.studentId != null ? String(selected.value.studentId) : '')

const filtered = computed(() => {
  const kw = keyword.value.trim()
  if (kw === '') {
    return options.value
  }
  return options.value.filter(
    (item) => (item.studentName ?? '').includes(kw) || (item.studentNo ?? '').includes(kw),
  )
})

/** 按班级分组渲染 optgroup：同名同姓时班级是唯一的区分信息。 */
const groups = computed(() => {
  const buckets = new Map<string, { key: string; label: string; students: StudentOption[] }>()
  for (const item of filtered.value) {
    const code = item.classCode ?? ''
    const bucket = buckets.get(code) ?? {
      key: code === '' ? 'unassigned' : code,
      label: item.className || code || '未分班',
      students: [],
    }
    bucket.students.push(item)
    buckets.set(code, bucket)
  }
  return [...buckets.values()]
})

const currentLabel = computed(() => {
  const current = selected.value
  if (!current) {
    return ''
  }
  return [current.studentName, current.studentNo, current.className]
    .filter((item) => item != null && item !== '')
    .join(' · ')
})

function toScoped(item: StudentOption): ScopedStudent {
  return {
    studentId: item.studentId,
    studentName: item.studentName,
    studentNo: item.studentNo,
    classCode: item.classCode,
    className: item.className,
  }
}

function onPick(): void {
  const picked = options.value.find((item) => String(item.studentId) === pickedId.value)
  select(picked ? toScoped(picked) : null)
}

function onClear(): void {
  pickedId.value = ''
  clear()
}

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    options.value = await fetchStudentOptions()
    const current = selected.value
    if (current && !options.value.some((item) => String(item.studentId) === String(current.studentId))) {
      // 选择不在清单里：说明已不在数据范围（转班/毕业/授权收回），不能继续看
      onClear()
    }
  } catch (e) {
    options.value = []
    error.value = isApiError(e) ? e : null
  } finally {
    loading.value = false
  }
}

onMounted(load)

/** 其他位置（如读存储）改动选择时，让下拉框跟着回显。 */
watch(
  () => selected.value?.studentId,
  (id: IdValue | null | undefined) => {
    pickedId.value = id == null ? '' : String(id)
  },
)
</script>

<template>
  <div class="scope">
    <div class="scope__row">
      <span class="scope__label">学生档案</span>
      <input
        v-model="keyword"
        type="search"
        class="scope__search"
        placeholder="筛选姓名 / 学号"
        aria-label="筛选学生"
      />
      <select
        v-model="pickedId"
        class="scope__select"
        :disabled="loading || options.length === 0"
        aria-label="选择学生档案"
        @change="onPick"
      >
        <option :value="''">
          {{ loading ? '加载中…' : options.length === 0 ? '没有可选学生' : '请选择学生…' }}
        </option>
        <optgroup v-for="group in groups" :key="group.key" :label="group.label">
          <option v-for="item in group.students" :key="String(item.studentId)" :value="String(item.studentId)">
            {{ item.studentName || '未命名' }}（{{ item.studentNo || item.studentId }}）
          </option>
        </optgroup>
      </select>
      <button type="button" class="scope__btn" :disabled="loading" @click="load">
        {{ loading ? '刷新中…' : '刷新' }}
      </button>
      <RouterLink v-if="isViewer" class="scope__link" to="/college-students">
        按学院 / 班级筛选
      </RouterLink>
    </div>

    <p v-if="error" class="scope__error">
      <strong>{{ error.code }}</strong>
      <span>{{ error.message }}</span>
      <button type="button" class="scope__link" @click="load">重试</button>
    </p>
    <p v-else-if="!loading && options.length === 0" class="scope__hint">
      <template v-if="isViewer">
        全院当前没有可查阅学生。若刚导入学生，请刷新；仍为空请联系管理员检查学籍数据。
      </template>
      <template v-else>
        当前范围内没有可选学生：若是辅导员，请确认管理员已把你绑定为班主任；管理员需持临时只读授权。
      </template>
    </p>
    <p v-else-if="selected" class="scope__current">
      <span class="scope__current-tag">正在查看</span>
      <strong>{{ currentLabel }}</strong>
      <button type="button" class="scope__link" @click="onClear">退出查看</button>
    </p>
  </div>
</template>

<style scoped>
.scope {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  background: var(--color-surface);
  box-shadow: var(--shadow);
}

.scope__row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.scope__label {
  flex: none;
  color: var(--color-text-muted);
  font-size: 12.5px;
  font-weight: 500;
}

.scope__search,
.scope__select {
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-text);
  font-size: 13px;
}

.scope__search {
  width: 150px;
}

.scope__select {
  min-width: 220px;
  max-width: 320px;
}

.scope__select:disabled {
  color: var(--color-text-muted);
  background: #f9fafb;
}

.scope__btn {
  height: 30px;
  padding: 0 12px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-primary);
  font-size: 13px;
}

.scope__btn:hover:not(:disabled) {
  border-color: #bfdbfe;
  background: #eff6ff;
}

.scope__btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.scope__current {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 12.5px;
}

.scope__current-tag {
  flex: none;
  padding: 1px 8px;
  border: 1px solid #bfdbfe;
  border-radius: 999px;
  background: #eff6ff;
  color: var(--color-primary-dark);
  font-size: 12px;
}

.scope__current strong {
  color: var(--color-text);
  font-weight: 600;
}

.scope__hint,
.scope__error {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
}

.scope__hint {
  color: var(--color-text-muted);
}

.scope__error {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--color-danger);
}

.scope__link {
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12.5px;
  text-decoration: underline;
}
</style>
