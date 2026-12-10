import { computed, readonly, ref } from 'vue'
import type { IdValue } from '@/api/types'
import { getUser } from './session'

/**
 * 辅导员/管理员「当前正在查看的学生档案」。
 *
 * <p>六大板块详情接口的路径参数是 {@code studentId}，而教师账号本身没有这个 ID。
 * 早期实现直接回落到演示学生 1001，结果辅导员进任何一个板块都看到同一个学生的内容 ——
 * 这就是「串档」的来源。本模块把「看谁」变成一个显式选择：未选择就不加载任何板块数据。</p>
 *
 * <p>三条约束：</p>
 * <ol>
 *   <li><b>按登录用户隔离</b>：存储键带上 userId，换账号登录不会继承上一个人的选择；</li>
 *   <li><b>刷新手不丢</b>：用 sessionStorage 而不是内存变量，切板块、刷新页面后选择仍在，
 *       但关掉标签页即清空，避免把「上次看的某个学生」长期留在机器上；</li>
 *   <li><b>不做权限判定</b>：这里只是一个「UI 选择」，该学生是否在辅导员带班范围内，
 *       仍由服务端在板块详情/学生清单接口上二次校验。</li>
 * </ol>
 */

export interface ScopedStudent {
  /** 学生 ID，板块详情的路径参数；雪花 ID 可能是字符串，比较前先 String() 归一 */
  studentId: IdValue
  /** 姓名，仅用于页面标题与选择器回显 */
  studentName?: string
  /** 学号，用于区分同名 */
  studentNo?: string
  /** 班级编码 */
  classCode?: string
  /** 班级名称 */
  className?: string
}

const KEY_PREFIX = 'growth.scope.student.'

/** 当前选择；同一时间只有一个「正在查看的学生」。 */
const selected = ref<ScopedStudent | null>(null)

/** 当前 ref 归属的登录用户，用于发现账号切换后重新读一次存储。 */
let ownerId: number | null = null

function storageKey(userId: number): string {
  return `${KEY_PREFIX}${userId}`
}

function readStored(userId: number): ScopedStudent | null {
  try {
    const raw = sessionStorage.getItem(storageKey(userId))
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw) as Partial<ScopedStudent>
    // 存储里的脏数据（手改、旧版本结构）按「未选择」处理，不要让它进到请求路径里。
    // 后端可能把雪花 ID 序列化成字符串，因此两种类型都要接受（早期只认 number 会丢掉选择）。
    const rawId = parsed?.studentId
    if (rawId == null) {
      return null
    }
    if (typeof rawId === 'string') {
      if (rawId.trim() === '') {
        return null
      }
    } else if (typeof rawId !== 'number' || rawId <= 0) {
      return null
    }
    return {
      studentId: rawId,
      studentName: parsed.studentName,
      studentNo: parsed.studentNo,
      classCode: parsed.classCode,
      className: parsed.className,
    }
  } catch {
    return null
  }
}

function writeStored(userId: number, student: ScopedStudent | null): void {
  try {
    if (student) {
      sessionStorage.setItem(storageKey(userId), JSON.stringify(student))
    } else {
      sessionStorage.removeItem(storageKey(userId))
    }
  } catch {
    // 隐私模式下 sessionStorage 可能不可写：退化为仅本次页面有效，不影响功能
  }
}

/** 首次访问或账号切换时，把存储里的选择同步到 ref。 */
function ensureOwner(): void {
  const id = getUser()?.userId ?? 0
  if (ownerId === id) {
    return
  }
  ownerId = id
  selected.value = id > 0 ? readStored(id) : null
}

/**
 * 板块页与选择器共用的选择状态。
 *
 * <p>返回的 {@code selected} 是只读视图：写入只能走 {@code select}，
 * 以保证 ref 与 sessionStorage 永远一致（否则刷新后回显与请求会不一致）。</p>
 */
export function useStudentScope() {
  ensureOwner()
  const user = getUser()

  /** 教师 / 管理员 / 查阅员是「看别人档案」的视角，需要先选学生。 */
  const isStaff = computed(
    () => user?.role === 'COU' || user?.role === 'ADMIN' || user?.role === 'VIEWER',
  )

  /** 学生看自己，没有选择器。 */
  const isStudent = computed(() => user?.role === 'STU')

  function select(student: ScopedStudent | null): void {
    ensureOwner()
    const normalized = student == null
      ? null
      : {
          studentId: student.studentId,
          studentName: student.studentName,
          studentNo: student.studentNo,
          classCode: student.classCode,
          className: student.className,
        }
    selected.value = normalized
    if (ownerId != null && ownerId > 0) {
      writeStored(ownerId, normalized)
    }
  }

  function clear(): void {
    select(null)
  }

  return { isStaff, isStudent, selected: readonly(selected), select, clear }
}
