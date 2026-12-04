import { createRouter, createWebHistory } from 'vue-router'
import { getUser, isLoggedIn } from '@/auth/session'
import type { UserRole } from '@/api/types'
import HomeView from '@/views/HomeView.vue'

/**
 * 路由元信息。
 *
 * <p>{@code public} 标记匿名可访问；{@code roles} 是基础角色白名单；
 * {@code sysAdmin} 表示该页属于「系统管理」，持系统管理位的人也可以进入
 * （含基础角色不是管理员的账号）。刻意不伪造一个 `SYS_ADMIN` 角色串混进
 * {@code roles}：管理位不是角色，混进去会让所有按角色判定的地方都多一个假角色。</p>
 */
declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    public?: boolean
    roles?: UserRole[]
    sysAdmin?: boolean
  }
}

/**
 * 路由按六大板块划分，一个板块一个路由、一个独立视图文件。
 *
 * <p>这样两位开发者各自负责的板块不会互相改动同一个文件；
 * 板块内的子页面（如学业发展下的证书列表）在对应视图下追加子路由即可。</p>
 *
 * <p>{@code meta.public} 标记匿名可访问的页面（目前只有登录页）；
 * {@code meta.roles} 声明角色要求，登录校验与角色校验都在全局守卫里做一次，
 * 页面组件不再各自判断，避免漏判。</p>
 */
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '登录', public: true },
    },
    {
      path: '/',
      name: 'home',
      component: HomeView,
      meta: { title: '总览' },
    },
    {
      path: '/sections/basic',
      name: 'section-basic',
      component: () => import('@/views/sections/BasicSectionView.vue'),
      meta: { title: '基本信息' },
    },
    {
      path: '/sections/academic',
      name: 'section-academic',
      component: () => import('@/views/sections/AcademicSectionView.vue'),
      meta: { title: '学业发展' },
    },
    {
      path: '/sections/interest',
      name: 'section-interest',
      component: () => import('@/views/sections/InterestSectionView.vue'),
      meta: { title: '兴趣特长' },
    },
    {
      path: '/sections/life',
      name: 'section-life',
      component: () => import('@/views/sections/LifeSectionView.vue'),
      meta: { title: '生活心理' },
    },
    {
      path: '/sections/career',
      name: 'section-career',
      component: () => import('@/views/sections/CareerSectionView.vue'),
      meta: { title: '职业规划' },
    },
    {
      path: '/sections/mentor',
      name: 'section-mentor',
      component: () => import('@/views/sections/MentorSectionView.vue'),
      meta: { title: '导师寄语' },
    },
    {
      path: '/resume',
      name: 'resume',
      component: () => import('@/views/ResumeView.vue'),
      // 简历只面向学生本人：服务端限定「仅 STU 且只能是本人」，前端路由再挡一层
      meta: { title: '我的简历', roles: ['STU'] },
    },
    {
      path: '/class-export',
      name: 'class-export',
      component: () => import('@/views/admin/ClassExportView.vue'),
      meta: { title: '班级导出', roles: ['COU'] },
    },
    {
      path: '/changes',
      name: 'changes',
      component: () => import('@/views/ChangeLogView.vue'),
      meta: { title: '变更记录', roles: ['STU', 'COU', 'ADMIN'] },
    },
    {
      path: '/review',
      name: 'review-list',
      component: () => import('@/views/review/ReviewListView.vue'),
      meta: { title: '审核工作台', roles: ['COU', 'ADMIN'] },
    },
    {
      path: '/college-students',
      name: 'college-students',
      component: () => import('@/views/CollegeStudentListView.vue'),
      // 查阅员（教务处 / 学院领导）专属：全院学生按学院/班级/姓名/学号筛选后查看档案
      meta: { title: '全院学生', roles: ['VIEWER'] },
    },
    {
      path: '/ledger',
      name: 'ledger-list',
      component: () => import('@/views/ledger/LedgerView.vue'),
      // 台账是业务数据视图：辅导员只看本班，管理员需持临时授权（服务端二次校验）
      meta: { title: '班级台账', roles: ['COU', 'ADMIN'] },
    },
    {
      path: '/review/:code/:studentId',
      name: 'review-detail',
      component: () => import('@/views/review/ReviewDetailView.vue'),
      meta: { title: '审核详情', roles: ['COU', 'ADMIN'] },
    },
    {
      path: '/enroll',
      name: 'enroll',
      component: () => import('@/views/EnrollView.vue'),
      // 建档是辅导员的业务写操作，管理员为只读授权，不在角色范围内
      meta: { title: '批量建档', roles: ['COU'] },
    },
    {
      path: '/archive',
      name: 'archive',
      component: () => import('@/views/ArchiveView.vue'),
      // 归档是辅导员的业务写操作，管理员为只读授权，不在角色范围内
      meta: { title: '毕业归档', roles: ['COU'] },
    },
    {
      path: '/admin/permissions',
      name: 'admin-permissions',
      component: () => import('@/views/admin/PermissionView.vue'),
      // 管理员专属：只配置字段编辑权限，不接触档案内容
      meta: { title: '字段权限配置', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/fields',
      name: 'admin-fields',
      component: () => import('@/views/admin/FieldDefView.vue'),
      // 管理员专属：字段定义增改、必填/类型/选项/权限位配置
      meta: { title: '字段定义', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/import',
      name: 'admin-import',
      component: () => import('@/views/admin/StudentImportView.vue'),
      // 学生导入：辅导员本班、管理员全部班级
      meta: { title: '学生导入', roles: ['COU', 'ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/temp-grants',
      name: 'admin-temp-grants',
      component: () => import('@/views/admin/TempGrantView.vue'),
      meta: { title: '临时授权', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/unfreeze',
      name: 'admin-unfreeze',
      component: () => import('@/views/admin/UnfreezeView.vue'),
      meta: { title: '解冻审批', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/dicts',
      name: 'admin-dicts',
      component: () => import('@/views/admin/DictView.vue'),
      meta: { title: '数据字典', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/audit',
      name: 'admin-audit',
      component: () => import('@/views/admin/AuditView.vue'),
      // 管理员专属：审计与登录日志查询
      meta: { title: '审计日志', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/org',
      name: 'admin-org',
      component: () => import('@/views/admin/OrgView.vue'),
      // 管理员专属：学院/专业/班级与辅导员绑定，不接触档案内容
      meta: { title: '组织架构', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/admin/accounts',
      name: 'admin-accounts',
      component: () => import('@/views/admin/AccountView.vue'),
      // 管理员专属：账号开通、停用、重置密码、角色分配
      meta: { title: '账号管理', roles: ['ADMIN'], sysAdmin: true },
    },
    {
      path: '/change-password',
      name: 'change-password',
      component: () => import('@/views/ChangePasswordView.vue'),
      // 登录后即可访问：首次登录未改密的账号只能停在这里
      meta: { title: '修改密码' },
    },
    {
      path: '/forbidden',
      name: 'forbidden',
      component: () => import('@/views/ForbiddenView.vue'),
      meta: { title: '没有访问权限' },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { title: '页面不存在', public: true },
    },
  ],
  scrollBehavior: () => ({ top: 0 }),
})

/**
 * 全局守卫：未登录拦截 + 角色拦截。
 *
 * <p>未登录时带上原地址跳登录页，登录后回到原处；已登录时访问登录页直接回总览。
 * 角色不匹配跳到 /forbidden 而不是静默回首页——否则用户会以为页面不存在。</p>
 */
router.beforeEach((to) => {
  const loggedIn = isLoggedIn()

  if (to.meta.public !== true && !loggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  /**
   * 首次登录未改密：除改密页外一律拦回。
   *
   * <p>服务端同样有拦截（EC-40305），前端这层只是别让用户点了必然失败；
   * 改密成功后 {@code saveSession} 会把标记清掉，守卫随即放行。</p>
   */
  if (loggedIn && getUser()?.mustChangePassword === true && to.name !== 'change-password') {
    return { name: 'change-password' }
  }

  if (to.name === 'login' && loggedIn) {
    return { name: 'home' }
  }

  const roles = to.meta.roles
  if (Array.isArray(roles) && roles.length > 0) {
    const user = getUser()
    const roleOk = user != null && roles.includes(user.role)
    const bitOk = user?.sysAdmin === true
    // 系统管理页（meta.sysAdmin）两种通行证：持系统管理位，或基础角色本来就是
    // 该页的业务角色（辅导员进「学生导入」）。管理员的基础角色不再自动算通行证：
    // 管理位被收回后，/admin/* 对他必须是 403，而不是进去看一堆报错。
    const allowed = to.meta.sysAdmin === true
      ? bitOk || (roleOk && user?.role !== 'ADMIN')
      : roleOk
    if (!allowed) {
      return { name: 'forbidden' }
    }
  }

  /**
   * 总览是教师/管理员的数据看板入口，学生侧边栏里没有这一项，
   * 直接访问或登录后默认回跳时落到「基本信息」，避免停在无菜单高亮的页面上。
   *
   * <p>口径已确认：学生首页就是「基本信息」，不是 403、也不是给他单独开一个总览。
   * 登录页默认回跳 '/' 时同样走这里，因此登录后 URL 会稳定落在 /sections/basic。</p>
   */
  if (to.name === 'home' && getUser()?.role === 'STU') {
    return { name: 'section-basic' }
  }

  /**
   * 无临时授权的管理员（{@code tempGrant=false}）默认没有业务数据权限：
   * 看板与待审列表返回 EC-40302，板块详情只回空视图。
   *
   * <p>菜单里这些项已按授权隐藏，这里必须同步兜住「手输 URL / 收藏夹」的路径，
   * 否则隐藏菜单只是掩耳盗铃。唯一可用的页面是系统管理，默认送字段权限配置。</p>
   *
   * <p><b>这段只对基础角色是 ADMIN 的账号生效</b>：持系统管理位的学生不是管理员，
   * 他有自己的档案页，不能被踢到 /admin/permissions。</p>
   */
  const current = getUser()
  if (current?.role === 'ADMIN' && current.tempGrant !== true) {
    if (current.sysAdmin !== true) {
      // 管理位已被收回：业务数据要临时授权、系统页面要管理位，没有任何可用页面
      return to.name === 'change-password' || to.name === 'forbidden'
        ? true
        : { name: 'forbidden' }
    }
    const name = String(to.name ?? '')
    const needsBusinessData =
      name === 'home' || name.startsWith('section-') || name.startsWith('review') || name.startsWith('ledger')
    if (needsBusinessData) {
      return { name: 'admin-permissions' }
    }
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 学生成长档案平台` : '学生成长档案平台'
})

export default router
