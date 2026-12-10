<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { fetchStudentOptions } from '@/api/students'
import { isApiError, type ApiError } from '@/api/http'
import type { StudentOption } from '@/api/types'
import { useStudentScope } from '@/auth/studentScope'
import PageHeader from '@/components/PageHeader.vue'

/**
 * 全院学生（查阅员专属）。
 *
 * <p>教务处老师 / 学院领导按学院、班级、姓名、学号筛选全院学生，选定后进入该学生
 * 六大板块的只读档案。数据范围由服务端按角色收口（查阅员 = 全院），
 * 前端只负责展示与筛选，不把「筛选结果」当成权限。</p>
 *
 * <p>筛选全部在前端完成：清单接口一次最多返回 500 条，学院与班级由返回行的组织归属
 * 现场去重得到，避免为了几个下拉框再请求一个组织树接口（查阅员也没有组织维护权限）。</p>
 */
const router = useRouter()
const { selected, select } = useStudentScope()

const options = ref<StudentOption[]>([])
const loading = ref(false)
const error = ref<ApiError | null>(null)

/** 四个筛选条件：学院 / 班级 / 姓名 / 学号（姓名与学号共用一个关键字输入框）。 */
const collegeKey = ref('')
const classCode = ref('')
const keyword = ref('')

/** 行的学院键：优先学院名，缺失时回落编码；两者都没有归入「未归属学院」。 */
function collegeKeyOf(row: StudentOption): string {
  return row.collegeName || row.collegeCode || ''
}

function collegeLabelOf(row: StudentOption): string {
  return row.collegeName || row.collegeCode || '未归属学院'
}

function classLabelOf(row: StudentOption): string {
  return row.className || row.classCode || '未分班'
}

/** 学院下拉：来自清单去重，按名称排序。 */
const colleges = computed(() => {
  const seen = new Map<string, string>()
  for (const row of options.value) {
    const key = collegeKeyOf(row)
    if (key !== '' && !seen.has(key)) {
      seen.set(key, collegeLabelOf(row))
    }
  }
  return [...seen.entries()].map(([value, label]) => ({ value, label }))
})

/** 班级下拉：先按已选学院缩小范围，再按班级去重。 */
const classes = computed(() => {
  const seen = new Map<string, string>()
  for (const row of options.value) {
    if (collegeKey.value !== '' && collegeKeyOf(row) !== collegeKey.value) {
      continue
    }
    const code = row.classCode ?? ''
    if (code !== '' && !seen.has(code)) {
      seen.set(code, classLabelOf(row))
    }
  }
  return [...seen.entries()].map(([value, label]) => ({ value, label }))
})

const filtered = computed(() => {
  const kw = keyword.value.trim()
  return options.value.filter((row) => {
    if (collegeKey.value !== '' && collegeKeyOf(row) !== collegeKey.value) {
      return false
    }
    if (classCode.value !== '' && (row.classCode ?? '') !== classCode.value) {
      return false
    }
    if (kw !== '' && !(row.studentName ?? '').includes(kw) && !(row.studentNo ?? '').includes(kw)) {
      return false
    }
    return true
  })
})

const hasFilter = computed(
  () => collegeKey.value !== '' || classCode.value !== '' || keyword.value.trim() !== '',
)

/** 切换学院后，原来选中的班级若不属于该学院就清掉，避免出现「学院 A + 班级 B」的空结果。 */
watch(collegeKey, () => {
  if (classCode.value !== '' && !classes.value.some((item) => item.value === classCode.value)) {
    classCode.value = ''
  }
})

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    options.value = await fetchStudentOptions()
  } catch (e) {
    options.value = []
    error.value = isApiError(e) ? e : null
  } finally {
    loading.value = false
  }
}

function reset(): void {
  collegeKey.value = ''
  classCode.value = ''
  keyword.value = ''
}

function openProfile(row: StudentOption): void {
  select({
    studentId: row.studentId,
    studentName: row.studentName,
    studentNo: row.studentNo,
    classCode: row.classCode,
    className: row.className,
  })
  void router.push({ name: 'section-basic' })
}

function isCurrent(row: StudentOption): boolean {
  // 大 ID 后端序列化为字符串、种子学生仍是数字，直接用 === 会误判，统一按字符串比较。
  if (selected.value?.studentId == null) return false
  return String(selected.value.studentId) === String(row.studentId)
}

onMounted(load)
</script>

<template>
  <section class="college-students">
    <PageHeader
      title="全院学生"
      desc="按学院、班级、姓名或学号筛选全院学生，进入后只读查看六个板块；查阅员不能修改任何数据。"
    >
      <template #aside>
        <span class="tag">全院 {{ options.length }} 人</span>
        <span class="tag tag--muted">筛选后 {{ filtered.length }} 人</span>
      </template>
    </PageHeader>

    <p v-if="error" class="banner banner--error">
      {{ error.message }}（{{ error.code }}）
      <button type="button" class="link" @click="load">重试</button>
    </p>

    <section class="card">
      <div class="filters">
        <label class="filter">
          <span>学院</span>
          <select v-model="collegeKey">
            <option value="">全部学院</option>
            <option v-for="item in colleges" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
        </label>
        <label class="filter">
          <span>班级</span>
          <select v-model="classCode">
            <option value="">全部班级</option>
            <option v-for="item in classes" :key="item.value" :value="item.value">
              {{ item.label }}
            </option>
          </select>
        </label>
        <label class="filter filter--grow">
          <span>姓名 / 学号</span>
          <input v-model="keyword" type="search" placeholder="输入姓名或学号" />
        </label>
        <button type="button" class="btn btn--ghost" :disabled="!hasFilter" @click="reset">
          清空筛选
        </button>
        <button type="button" class="btn" :disabled="loading" @click="load">
          {{ loading ? '刷新中…' : '刷新' }}
        </button>
      </div>

      <p class="hint">
        查阅员为只读角色：可以查看全院学生六个板块的全部内容并导出 Excel，不能新增、编辑、删除或提交任何数据。
      </p>

      <table>
        <thead>
          <tr>
            <th>学号</th>
            <th>姓名</th>
            <th>班级</th>
            <th>专业</th>
            <th>学院</th>
            <th class="ops-head">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in filtered" :key="row.studentId" :class="{ 'is-current': isCurrent(row) }">
            <td class="mono">{{ row.studentNo || '—' }}</td>
            <td>{{ row.studentName || '未命名' }}</td>
            <td>{{ classLabelOf(row) }}</td>
            <td>{{ row.majorName || '—' }}</td>
            <td>{{ collegeLabelOf(row) }}</td>
            <td class="ops">
              <button type="button" class="btn btn--small" @click="openProfile(row)">
                {{ isCurrent(row) ? '继续查看' : '查看档案' }}
              </button>
            </td>
          </tr>
          <tr v-if="!loading && filtered.length === 0">
            <td colspan="6" class="empty">
              {{ options.length === 0 ? '当前范围内没有学生' : '没有符合筛选条件的学生，试试放宽条件' }}
            </td>
          </tr>
        </tbody>
      </table>
    </section>
  </section>
</template>

<style scoped>
.college-students {
  display: grid;
  gap: 16px;
}

.tag {
  padding: 2px 10px;
  border: 1px solid #bfdbfe;
  border-radius: 999px;
  background: #eff6ff;
  color: var(--color-primary-dark);
  font-size: 12px;
}

.tag--muted {
  border-color: var(--color-border);
  background: #f9fafb;
  color: var(--color-text-muted);
}

.banner {
  margin: 0;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
}

.banner--error {
  border: 1px solid #fecaca;
  background: var(--color-danger-bg);
  color: var(--color-danger);
}

.link {
  padding: 0;
  border: none;
  background: transparent;
  color: var(--color-primary);
  font-size: 12.5px;
  text-decoration: underline;
}

.card {
  padding: 18px;
  border-radius: var(--radius);
  background: var(--color-surface);
  box-shadow: var(--shadow);
}

.filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 10px;
  margin-bottom: 12px;
}

.filter {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--color-text-muted);
}

.filter--grow {
  flex: 1 1 200px;
  max-width: 320px;
}

input,
select {
  height: 32px;
  padding: 0 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  color: var(--color-text);
  font-size: 13px;
}

.hint {
  margin: 0 0 10px;
  padding: 8px 10px;
  border: 1px solid #bfdbfe;
  border-radius: 6px;
  background: #eff6ff;
  color: #1e40af;
  font-size: 12.5px;
  line-height: 1.6;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

th,
td {
  padding: 8px 10px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
}

th {
  color: var(--color-text-muted);
  font-weight: 600;
}

tbody tr.is-current {
  background: #f0f7ff;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.ops-head,
.ops {
  width: 110px;
  text-align: right;
}

.btn {
  height: 32px;
  padding: 0 12px;
  border: 1px solid var(--color-primary);
  border-radius: 6px;
  background: var(--color-primary);
  color: #fff;
  cursor: pointer;
  font-size: 13px;
}

.btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.btn--small {
  height: 28px;
  padding: 0 10px;
  font-size: 12.5px;
}

.btn--ghost {
  border-color: var(--color-border);
  background: #fff;
  color: var(--color-text);
}

.empty {
  padding: 22px;
  color: var(--color-text-muted);
  text-align: center;
}
</style>
