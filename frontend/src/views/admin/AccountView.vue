<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  assignAccountRole,
  batchOpenAccounts,
  createAccount,
  fetchAccounts,
  grantSysAdmin,
  resetAccountPassword,
  transferSuperAdmin,
  updateAccountStatus,
  type AccountUser,
  type BatchOpenResult,
  type CreateAccountResult,
} from '@/api/account'
import { fetchOrgOptions, type OrgClassRow } from '@/api/org'
import { isApiError, type ApiError } from '@/api/http'
import type { UserRole } from '@/api/types'
import { getUser } from '@/auth/session'
import PageHeader from '@/components/PageHeader.vue'

/**
 * 账号管理。
 *
 * <p>列表按角色/状态/关键字筛选；支持单个开通、停用/启用、重置密码、
 * 角色分配，以及按班级为已有学生批量开通（初始密码身份证后六位）。</p>
 *
 * <p>「系统管理位」与「最高权限」是角色之上的两个布尔位：前者的按钮（授予/收回）
 * 与后者（转交）<b>只对持最高权限的登录账号渲染</b>。前端隐藏只是体验，
 * 服务端仍会用 {@code EC-40304} 拒绝越权调用。管理位不改变对方能看的档案，
 * 只决定他能否进入系统管理。</p>
 */
const rows = ref<AccountUser[]>([])
const total = ref(0)
const loading = ref(false)
const error = ref<ApiError | null>(null)
const message = ref('')
const classes = ref<OrgClassRow[]>([])
const selectedClasses = ref<string[]>([])
const batchResult = ref<BatchOpenResult | null>(null)
const created = ref<CreateAccountResult | null>(null)
const resetResult = ref<{ username: string; newPassword: string } | null>(null)

/** 当前登录账号：只有它持最高权限时才出现授权类按钮。 */
const me = getUser()
const canGrant = computed(() => me?.superAdmin === true)

const query = reactive({
  role: '',
  status: undefined as number | undefined,
  keyword: '',
  pageNum: 1,
  pageSize: 20,
})

const createForm = reactive<{
  role: UserRole
  username: string
  displayName: string
  studentId?: number
  password: string
}>({
  role: 'COU',
  username: '',
  displayName: '',
  password: '',
})

async function load(): Promise<void> {
  loading.value = true
  error.value = null
  try {
    const page = await fetchAccounts({
      role: query.role || undefined,
      status: query.status,
      keyword: query.keyword || undefined,
      pageNum: query.pageNum,
      pageSize: query.pageSize,
    })
    rows.value = page.records
    total.value = page.total
  } catch (e) {
    error.value = isApiError(e) ? e : null
  } finally {
    loading.value = false
  }
}

async function loadOptions(): Promise<void> {
  try {
    const options = await fetchOrgOptions()
    classes.value = options.classes
  } catch {
    classes.value = []
  }
}

function flash(text: string): void {
  message.value = text
  window.setTimeout(() => {
    if (message.value === text) message.value = ''
  }, 4000)
}

async function submitCreate(): Promise<void> {
  if (!createForm.displayName.trim()) return
  if (createForm.role === 'STU' && !createForm.studentId) return
  try {
    created.value = await createAccount({
      role: createForm.role,
      username: createForm.role === 'STU' ? undefined : createForm.username.trim(),
      displayName: createForm.displayName.trim(),
      studentId: createForm.role === 'STU' ? createForm.studentId : undefined,
      password: createForm.password.trim() || undefined,
    })
    createForm.username = ''
    createForm.displayName = ''
    createForm.studentId = undefined
    createForm.password = ''
    flash('账号已开通，初始密码仅展示一次')
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

async function reset(row: AccountUser): Promise<void> {
  try {
    const result = await resetAccountPassword(row.id)
    resetResult.value = { username: result.username, newPassword: result.newPassword }
    flash('密码已重置，请立即转告本人')
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

async function toggle(row: AccountUser): Promise<void> {
  try {
    await updateAccountStatus(row.id, row.status === 1 ? 0 : 1)
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

async function changeRole(row: AccountUser): Promise<void> {
  try {
    await assignAccountRole(row.id, row.role)
    flash('角色已调整：' + row.username)
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

/**
 * 授予 / 收回系统管理位。
 *
 * <p>收回会递增对方令牌版本：他当前登录的会话下一次请求即失效，重新登录后
 * 菜单里不再有系统管理。这一点在确认文案里写明，避免以为是「下次登录才生效」。</p>
 */
async function toggleSysAdmin(row: AccountUser): Promise<void> {
  const next = !row.sysAdmin
  const text = next
    ? `确认为「${row.displayName}（${row.username}）」授予系统管理位？对方可进入系统管理，但仍只能看自己权限范围内的档案。`
    : `确认收回「${row.displayName}（${row.username}）」的系统管理位？对方当前登录会立即失效，重新登录后菜单里不再有系统管理。`
  if (!window.confirm(text)) return
  try {
    await grantSysAdmin(row.id, next)
    flash(next ? '已授予系统管理位：' + row.username : '已收回系统管理位：' + row.username)
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

/** 转交最高权限：唯一，转出后自己失去两个位，必须由对方接手。 */
async function transfer(row: AccountUser): Promise<void> {
  const text =
    `确认把最高权限转交给「${row.displayName}（${row.username}）」？\n\n` +
    '转交后你的系统管理位与最高权限会立即清零，当前登录失效；对方获得授予/收回/转交的能力。此操作不可撤销。'
  if (!window.confirm(text)) return
  try {
    await transferSuperAdmin(row.id)
    flash('最高权限已转交给 ' + row.username + '，请通知对方重新登录')
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

/** 列表里的能力位标记；只有持最高权限的登录账号才需要看「谁授的」。 */
function grantNote(row: AccountUser): string {
  if (!row.sysAdmin) return ''
  const who = row.grantedByName ? '由 ' + row.grantedByName + ' 授予' : '迁移时自动升位'
  const when = row.grantedAt ? ' · ' + formatTime(row.grantedAt) : ''
  return who + when
}

async function openBatch(): Promise<void> {
  if (selectedClasses.value.length === 0) return
  try {
    batchResult.value = await batchOpenAccounts([...selectedClasses.value])
    flash(`批量开通完成：新建 ${batchResult.value.created} 个，跳过 ${batchResult.value.skipped} 个`)
    await load()
  } catch (e) {
    error.value = isApiError(e) ? e : null
  }
}

function toggleClass(code: string): void {
  const index = selectedClasses.value.indexOf(code)
  if (index >= 0) selectedClasses.value.splice(index, 1)
  else selectedClasses.value.push(code)
}

function formatTime(value?: string): string {
  return value ? value.replace('T', ' ').slice(0, 19) : '—'
}

onMounted(async () => {
  await Promise.all([load(), loadOptions()])
})
</script>

<template>
  <section class="admin">
    <PageHeader
      title="账号管理"
      desc="学生账号 id 与学籍绑定，登录名固定为学号；初始密码按身份证后六位生成。"
    >
      <template #aside>
        <span class="tag">{{ total }} 个账号</span>
      </template>
    </PageHeader>

    <p v-if="error" class="banner banner--error">{{ error.message }}（{{ error.code }}）</p>
    <p v-if="message" class="banner banner--ok">{{ message }}</p>

    <section class="card">
      <h2>筛选</h2>
      <div class="form">
        <select v-model="query.role" @change="query.pageNum = 1; load()">
          <option value="">全部角色</option>
          <option value="STU">学生</option>
          <option value="COU">辅导员</option>
          <option value="ADMIN">管理员</option>
          <option value="VIEWER">查阅员</option>
        </select>
        <select v-model="query.status" @change="query.pageNum = 1; load()">
          <option :value="undefined">全部状态</option>
          <option :value="1">启用</option>
          <option :value="0">停用</option>
        </select>
        <input v-model="query.keyword" placeholder="登录名 / 姓名" @keyup.enter="query.pageNum = 1; load()" />
        <button class="btn" @click="query.pageNum = 1; load()">查询</button>
      </div>

      <table>
        <thead>
          <tr>
            <th>登录名</th><th>姓名</th><th>角色</th><th>学号/班级</th>
            <th>管理位</th><th>状态</th><th>最近登录</th><th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td>{{ row.username }}</td>
            <td>{{ row.displayName }}</td>
            <td>
              <select v-if="!row.studentId" v-model="row.role" @change="changeRole(row)">
                <option value="STU">学生</option>
                <option value="COU">辅导员</option>
                <option value="ADMIN">管理员</option>
                <option value="VIEWER">查阅员</option>
              </select>
              <span v-else>{{ row.roleLabel }}</span>
            </td>
            <td>{{ row.studentNo || '—' }} {{ row.className ? ' / ' + row.className : '' }}</td>
            <td class="grants">
              <span v-if="row.superAdmin" class="tag tag--super">最高权限</span>
              <span v-if="row.sysAdmin" class="tag">系统管理位</span>
              <span v-if="!row.sysAdmin" class="muted">—</span>
              <small v-if="grantNote(row)" class="muted">{{ grantNote(row) }}</small>
            </td>
            <td>{{ row.status === 1 ? '启用' : '停用' }}</td>
            <td>{{ formatTime(row.lastLoginAt) }}</td>
            <td class="ops">
              <button class="btn btn--small btn--ghost" @click="reset(row)">重置密码</button>
              <button class="btn btn--small btn--ghost" @click="toggle(row)">
                {{ row.status === 1 ? '停用' : '启用' }}
              </button>
              <template v-if="canGrant">
                <!-- 收回只对「不持最高权限」的人显示：持最高权限必须先转交 -->
                <button
                  v-if="row.sysAdmin && !row.superAdmin && row.id !== me?.userId"
                  class="btn btn--small btn--ghost"
                  @click="toggleSysAdmin(row)"
                >收回系统管理</button>
                <button
                  v-else-if="!row.sysAdmin && row.status === 1"
                  class="btn btn--small btn--ghost"
                  @click="toggleSysAdmin(row)"
                >授予系统管理</button>
                <button
                  v-if="row.id !== me?.userId && row.status === 1"
                  class="btn btn--small btn--ghost"
                  @click="transfer(row)"
                >转交最高权限</button>
              </template>
            </td>
          </tr>
          <tr v-if="!loading && rows.length === 0">
            <td colspan="8" class="empty">暂无账号</td>
          </tr>
        </tbody>
      </table>

      <div class="pager">
        <button class="btn btn--small btn--ghost" :disabled="query.pageNum <= 1" @click="query.pageNum--; load()">上一页</button>
        <span class="muted">第 {{ query.pageNum }} 页 / 共 {{ Math.max(1, Math.ceil(total / query.pageSize)) }} 页</span>
        <button
          class="btn btn--small btn--ghost"
          :disabled="query.pageNum * query.pageSize >= total"
          @click="query.pageNum++; load()"
        >下一页</button>
      </div>
    </section>

    <section class="card">
      <h2>开通账号</h2>
      <p class="muted">
        开通「管理员」角色会同时授予系统管理位（不授予最高权限，最高权限只能转交）；
        学生/辅导员账号需要系统能力时，再在列表里单独授予，不影响他能看的档案。
      </p>
      <div class="form">
        <select v-model="createForm.role">
          <option value="COU">辅导员</option>
          <option value="ADMIN">管理员</option>
          <option value="VIEWER">查阅员（全院只读）</option>
          <option value="STU">学生</option>
        </select>
        <input v-if="createForm.role === 'STU'" v-model.number="createForm.studentId" type="number" placeholder="学生 ID（如 1001）" />
        <input v-else v-model="createForm.username" placeholder="登录名" />
        <input v-model="createForm.displayName" placeholder="姓名" />
        <input v-model="createForm.password" placeholder="初始密码（可空，自动生成）" />
        <button class="btn" @click="submitCreate">开通</button>
      </div>
      <p v-if="created" class="banner banner--ok">
        已开通 {{ created.username }}（{{ created.roleLabel }}），初始密码：<strong>{{ created.initialPassword }}</strong>
      </p>
      <p v-if="resetResult" class="banner banner--ok">
        {{ resetResult.username }} 的新密码：<strong>{{ resetResult.newPassword }}</strong>
      </p>
    </section>

    <section class="card">
      <h2>批量开通（按班级）</h2>
      <p class="muted">为所选班级中「已有学生主数据、尚未开通账号」的学生建号，已有的自动跳过。</p>
      <div class="chips">
        <label v-for="c in classes" :key="c.classCode" class="chip">
          <input
            type="checkbox"
            :checked="selectedClasses.includes(c.classCode)"
            @change="toggleClass(c.classCode)"
          />
          {{ c.className }}（{{ c.studentCount }} 人）
        </label>
      </div>
      <button class="btn" :disabled="selectedClasses.length === 0" @click="openBatch">批量开通</button>
      <div v-if="batchResult" class="result">
        <p class="muted">
          学生 {{ batchResult.totalStudents }}，新建 {{ batchResult.created }}，跳过 {{ batchResult.skipped }}
        </p>
        <table v-if="batchResult.accounts.length > 0">
          <thead><tr><th>学号</th><th>姓名</th><th>登录名</th><th>初始密码</th></tr></thead>
          <tbody>
            <tr v-for="item in batchResult.accounts" :key="item.studentId">
              <td>{{ item.studentNo }}</td>
              <td>{{ item.studentName }}</td>
              <td>{{ item.username }}</td>
              <td>{{ item.initialPassword }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </section>
</template>

<style scoped>
/* 内边距交给公共框架，页头才能与其他页面在同一位置起排 */
.admin {
  display: grid;
  gap: 16px;
}
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: 13px;
}
.card {
  background: var(--color-surface);
  border-radius: var(--radius);
  box-shadow: var(--shadow);
  padding: 18px;
}
.card h2 {
  margin: 0 0 12px;
  font-size: 16px;
}
.form {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
input,
select {
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: #fff;
  font-size: 13px;
}
table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
th,
td {
  text-align: left;
  padding: 8px 10px;
  border-bottom: 1px solid var(--color-border);
}
th {
  color: var(--color-text-muted);
  font-weight: 600;
}
.ops {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.grants {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
}
.tag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  background: #eff6ff;
  color: var(--color-primary);
  font-size: 12px;
  white-space: nowrap;
}
.tag--super {
  background: #fef3c7;
  color: #92400e;
}
.btn {
  height: 34px;
  padding: 0 14px;
  border: none;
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
}
.btn--ghost {
  background: #fff;
  color: var(--color-text);
  border: 1px solid var(--color-border);
}
.banner {
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: 6px;
  font-size: 13px;
}
.banner--error {
  background: var(--color-danger-bg);
  color: var(--color-danger);
}
.banner--ok {
  background: var(--color-success-bg);
  color: var(--color-success);
}
.pager {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 12px;
}
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 10px 0;
}
.chip {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  font-size: 13px;
}
.result {
  margin-top: 12px;
}
.empty {
  text-align: center;
  color: var(--color-text-muted);
  padding: 20px;
}
</style>
