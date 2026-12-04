import type { UserRole } from './api/types'
import { SECTIONS } from './sectionMeta'

/**
 * 公共菜单模型。
 *
 * <p>菜单按角色计算，不放在组件模板里写死：新增板块或调整角色可见范围只改这里，
 * 侧边栏只负责渲染。菜单项的 {@code matchNames} 是「哪些路由命中后高亮」，
 * 详情页（如审核详情）与列表页共用一个菜单项，避免详情页菜单全灭。</p>
 */

export type NavIconName =
  | 'overview'
  | 'profile'
  | 'book'
  | 'star'
  | 'heart'
  | 'briefcase'
  | 'chat'
  | 'review'
  | 'settings'

export interface NavItem {
  /** 稳定标识，仅用于 key */
  key: string
  label: string
  icon: NavIconName
  to: string
  /** 命中即高亮的路由名 */
  matchNames: string[]
}

export interface NavGroup {
  key: string
  /** 分组标题；为空时只渲染间距，不渲染文字 */
  title?: string
  items: NavItem[]
}

/** 板块与图标的对应关系，与 sectionMeta 的 code 一致。 */
const SECTION_ICONS: Record<string, NavIconName> = {
  basic: 'profile',
  academic: 'book',
  interest: 'star',
  life: 'heart',
  career: 'briefcase',
  mentor: 'chat',
}

/** 六大板块，学生与教师/管理员共用同一份，顺序取自 sectionMeta。 */
const SECTION_ITEMS: NavItem[] = SECTIONS.map((section) => ({
  key: `section-${section.code}`,
  label: section.name,
  icon: SECTION_ICONS[section.code] ?? 'profile',
  to: `/sections/${section.code}`,
  matchNames: [`section-${section.code}`],
}))

/** 总览：教师/管理员的数据看板入口（KPI、六板块分布、班级完成率），学生不可见。 */
const OVERVIEW_ITEM: NavItem = {
  key: 'overview',
  label: '总览',
  icon: 'overview',
  to: '/',
  matchNames: ['home'],
}

/** 审核工作台：仅有审核权限的角色可见（服务端仍会二次校验权限）。 */
const REVIEW_ITEM: NavItem = {
  key: 'review',
  label: '审核工作台',
  icon: 'review',
  to: '/review',
  matchNames: ['review-list', 'review-detail'],
}

/**
 * 全院学生：查阅员专属的「先筛选、再查看档案」入口。
 *
 * <p>与顶部「学生档案」快捷选择条互补：这里提供学院 / 班级 / 姓名 / 学号四个筛选条件，
 * 适合教务处、学院领导按范围调阅；选中后同样进入六大板块的只读详情。</p>
 */
const COLLEGE_STUDENTS_ITEM: NavItem = {
  key: 'college-students',
  label: '全院学生',
  icon: 'profile',
  to: '/college-students',
  matchNames: ['college-students'],
}

/**
 * 我的简历：学生专属。
 *
 * <p>简历内容由服务端聚合本人档案生成，学生不能生成别人的；教师端不出现该入口。
 * 放在板块之后、变更记录之前，学生填完档案顺势就能导出简历。</p>
 */
const RESUME_ITEM: NavItem = {
  key: 'resume',
  label: '我的简历',
  icon: 'profile',
  to: '/resume',
  matchNames: ['resume'],
}

/**
 * 班级台账：辅导员看本班，持临时授权的管理员可看全部。
 *
 * <p>台账是业务数据视图，与审核工作台同组：辅导员的工作流是「台账发现待办 → 进审核」，
 * 两个入口放在一起才顺手。管理员不放在「审核」组，而是放进「系统管理」，
 * 因为管理员默认无业务数据权限，只有持授权时才出现，避免菜单里出现必然 403 的死链。</p>
 */
const LEDGER_ITEM: NavItem = {
  key: 'ledger',
  label: '班级台账',
  icon: 'review',
  to: '/ledger',
  matchNames: ['ledger-list'],
}

/**
 * 批量建档：仅辅导员可见。
 *
 * <p>建档是业务写操作，管理员为「临时只读授权」，服务端会返回 EC-40302，
 * 因此不在管理员菜单里出现，避免点进去才被拒。</p>
 */
const ENROLL_ITEM: NavItem = {
  key: 'enroll',
  label: '批量建档',
  icon: 'profile',
  to: '/enroll',
  matchNames: ['enroll'],
}

/**
 * 毕业归档：仅辅导员可见。
 *
 * <p>归档同样是业务写操作，管理员持的是一次性只读授权，服务端会拒绝，
 * 因此不出现在管理员菜单里。</p>
 */
const ARCHIVE_ITEM: NavItem = {
  key: 'archive',
  label: '毕业归档',
  icon: 'review',
  to: '/archive',
  matchNames: ['archive'],
}

/**
 * 字段权限配置：仅管理员可见。
 *
 * <p>这是管理员模式的系统能力，不属于档案内容编辑，因此与六个板块菜单分开，
 * 放在「系统管理」分组；学生与辅导员没有该项，路由守卫也会拦截。
 * 标签写全「字段权限配置」，与页面标题一致，避免被误读成账号/菜单权限。</p>
 */
const PERMISSION_ITEM: NavItem = {
  key: 'permissions',
  label: '字段权限配置',
  icon: 'settings',
  to: '/admin/permissions',
  matchNames: ['admin-permissions'],
}

/** 学生导入：辅导员导入本班、管理员导入全部班级。 */
const IMPORT_ITEM: NavItem = {
  key: 'import',
  label: '学生导入',
  icon: 'profile',
  to: '/admin/import',
  matchNames: ['admin-import'],
}

/** 临时授权：管理员申请/审批只读权限。 */
const TEMP_GRANT_ITEM: NavItem = {
  key: 'temp-grant',
  label: '临时授权',
  icon: 'settings',
  to: '/admin/temp-grants',
  matchNames: ['admin-temp-grants'],
}

/** 变更记录与申诉：学生本人、辅导员本班、管理员全部。 */
const CHANGE_ITEM: NavItem = {
  key: 'changes',
  label: '变更记录',
  icon: 'review',
  to: '/changes',
  matchNames: ['changes'],
}

/** 班级汇总 Excel：仅 COU 导出本班；敏感列由页面二次确认。 */
const CLASS_EXPORT_ITEM: NavItem = {
  key: 'class-export',
  label: '班级导出',
  icon: 'profile',
  to: '/class-export',
  matchNames: ['class-export'],
}

/** 数据字典：管理员维护字典项，停用项保留历史显示。 */
const DICT_ITEM: NavItem = {
  key: 'dicts',
  label: '数据字典',
  icon: 'settings',
  to: '/admin/dicts',
  matchNames: ['admin-dicts'],
}

/** 归档解冻审批：管理员处理 COU 的解冻申请（B-6）。 */
const UNFREEZE_ITEM: NavItem = {
  key: 'unfreeze',
  label: '解冻审批',
  icon: 'settings',
  to: '/admin/unfreeze',
  matchNames: ['admin-unfreeze'],
}

/** 审计日志：管理员专属，审计与登录日志查询。 */
const AUDIT_ITEM: NavItem = {
  key: 'audit',
  label: '审计日志',
  icon: 'settings',
  to: '/admin/audit',
  matchNames: ['admin-audit'],
}

/** 字段定义：管理员专属，维护字段类型/必填/校验器/选项/权限位。 */
const FIELD_DEF_ITEM: NavItem = {
  key: 'field-defs',
  label: '字段定义',
  icon: 'settings',
  to: '/admin/fields',
  matchNames: ['admin-fields'],
}

/** 组织架构：管理员专属，维护学院/专业/班级与辅导员绑定（不接触档案内容）。 */
const ORG_ITEM: NavItem = {
  key: 'org',
  label: '组织架构',
  icon: 'settings',
  to: '/admin/org',
  matchNames: ['admin-org'],
}

/** 账号管理：管理员专属，账号开通/停用/重置/角色分配（不接触档案内容）。 */
const ACCOUNT_ITEM: NavItem = {
  key: 'accounts',
  label: '账号管理',
  icon: 'profile',
  to: '/admin/accounts',
  matchNames: ['admin-accounts'],
}

/** 教师、管理员、查阅员共用一类菜单：总览 + 六大模块 + 业务入口。 */
export function isStaff(role: UserRole | undefined): boolean {
  return role === 'COU' || role === 'ADMIN' || role === 'VIEWER'
}

/**
 * 「系统管理」组的内容：与改造前管理员那一组逐项一致。
 *
 * <p>班级台账只在持临时授权时出现（无授权点进去必然 403，不能留死链）；
 * 无授权时该位置换成「变更记录」，与改造前的顺序保持一致。</p>
 */
function systemItems(tempGrant: boolean): NavItem[] {
  return [
    PERMISSION_ITEM,
    FIELD_DEF_ITEM,
    IMPORT_ITEM,
    ORG_ITEM,
    ACCOUNT_ITEM,
    TEMP_GRANT_ITEM,
    AUDIT_ITEM,
    tempGrant ? LEDGER_ITEM : CHANGE_ITEM,
    DICT_ITEM,
    UNFREEZE_ITEM,
  ]
}

/**
 * 去掉与已有分组重复的入口。
 *
 * <p>系统管理组是为「叠加」而设计的：学生持位后自己的板块组里已有变更记录，
 * 辅导员持位后「档案管理」组里已有学生导入。同一路径出现两次会让侧边栏出现
 * 两个同时高亮的项（check:nav 也会断言路径唯一），因此按路径去重，
 * 保留先出现的那一项。</p>
 */
function withoutDuplicatedPaths(existing: NavGroup[], items: NavItem[]): NavItem[] {
  const used = new Set(existing.flatMap((group) => group.items.map((item) => item.to)))
  return items.filter((item) => !used.has(item.to))
}

/**
 * 按角色与能力位返回左侧菜单分组。
 *
 * <p>学生只有六大板块；辅导员多「总览」（数据可视化入口）与审核工作台；
 * 查阅员（教务处 / 学院领导）多「总览」「全院学生」与六大板块，全部为只读入口。
 * 管理员的业务入口只有总览与审核——左侧不列六大板块（见下文）。
 * 顶部栏不区分角色，因此不在这个模型里。</p>
 *
 * <p><b>口径（已与产品确认，勿按"bug"改回）</b>：辅导员为 <b>总览 + 六大模块 + 审核工作台</b>
 * ——审核入口不能省：删掉后辅导员没有任何可点路径进入
 * /review（页面仍在，只是摸不到），因此保留审核项。若将来产品坚持 7 项，应同时给出另一个入口
 * （例如挂到总览页），不要只删这一行。班级台账对辅导员挂在「审核」分组，
 * 从台账发现待审再跳审核；对持授权管理员挂在「系统管理」分组，与业务写入口保持距离。</p>
 *
 * <p><b>系统管理位（{@code sysAdmin}）是可叠加的能力位</b>：它不改基础角色的
 * 业务菜单，只在末尾追加「系统管理」组。学生持位后是「六大板块 + 变更记录 + 系统管理」，
 * 不会冒出总览、审核工作台、批量建档、毕业归档、班级导出；辅导员持位后是
 * 「现有辅导员菜单 + 系统管理」。没有这个位的人，返回值与改造前逐字节一致。</p>
 *
 * <p><b>管理员菜单不含「六大板块」入口</b>：管理员的职责是配系统与审流程，不写档案内容；
 * 需要只读查看学生档案时走「审核工作台」的详情或直接访问板块页。这里只去掉侧边栏的
 * 六个入口，板块路由、页面与评审详情跳转都不动，手输 URL 照常可用。</p>
 *
 * <p><b>管理员按「临时授权」而非「角色」收敛业务菜单</b>：管理员默认无业务数据权限，
 * 无授权时看板、待审列表与台账返回 EC-40302、板块详情只回空视图，
 * 这些入口点进去必然被拒。因此只有持授权（{@code tempGrant}）时才出现
 * 总览、审核工作台与班级台账；无授权时只留系统管理，
 * 避免菜单里多项是死路。</p>
 */
export function navGroupsOf(
  role: UserRole | undefined,
  tempGrant = false,
  sysAdmin = false,
): NavGroup[] {
  const base = baseGroupsOf(role, tempGrant, sysAdmin)
  if (!sysAdmin || role === 'ADMIN') {
    return base
  }
  // 非管理员持位：在现有菜单末尾追加系统管理组，去掉与前面重复的入口
  const items = withoutDuplicatedPaths(base, systemItems(false))
  return items.length > 0 ? [...base, { key: 'system', title: '系统管理', items }] : base
}

function baseGroupsOf(
  role: UserRole | undefined,
  tempGrant: boolean,
  sysAdmin: boolean,
): NavGroup[] {
  if (role === 'ADMIN') {
    const items = systemItems(tempGrant)
    if (sysAdmin) {
      return tempGrant
        ? [
            { key: 'overview', items: [OVERVIEW_ITEM] },
            { key: 'review', title: '审核', items: [REVIEW_ITEM, CHANGE_ITEM] },
            { key: 'system', title: '系统管理', items },
          ]
        : [{ key: 'system', title: '系统管理', items }]
    }
    // 管理位已被收回的管理员：没有任何可用页面（业务数据要临时授权、系统页面要管理位），
    // 菜单留空，路由守卫会把人送到 /forbidden，而不是给一串必然 403 的入口。
    if (!tempGrant) {
      return []
    }
    // 只剩临时授权的只读浏览能力：看板与审核，不含任何系统管理入口
    return [
      { key: 'overview', items: [OVERVIEW_ITEM] },
      { key: 'review', title: '审核', items: [REVIEW_ITEM, CHANGE_ITEM] },
    ]
  }
  if (role === 'VIEWER') {
    // 查阅员与教师端同一套布局：总览 + 全院学生 + 六大板块。
    // 没有审核、建档、归档、台账、系统管理——这些都是写入口或管理员能力，
    // 服务端也会用 ViewerReadOnlyFilter 拒绝其写请求。
    return [
      { key: 'overview', items: [OVERVIEW_ITEM] },
      { key: 'college', title: '学生查阅', items: [COLLEGE_STUDENTS_ITEM] },
      { key: 'sections', title: '档案模块', items: SECTION_ITEMS },
    ]
  }
  if (isStaff(role)) {
    // 台账对辅导员挂在「审核」组（发现待办 → 进审核）：它属于业务数据视图，
    // 持位只增加系统能力，不改业务菜单。
    const reviewItems: NavItem[] =
      role === 'COU' ? [REVIEW_ITEM, LEDGER_ITEM, CHANGE_ITEM] : [REVIEW_ITEM, CHANGE_ITEM]
    const groups: NavGroup[] = [
      { key: 'overview', items: [OVERVIEW_ITEM] },
      { key: 'sections', title: '档案模块', items: SECTION_ITEMS },
      { key: 'review', title: '审核', items: reviewItems },
    ]
    // 档案管理只有辅导员有写权限；管理员保持只读，不出现建档/归档入口
    if (role === 'COU') {
      groups.push({ key: 'manage', title: '档案管理', items: [ENROLL_ITEM, ARCHIVE_ITEM, IMPORT_ITEM, CLASS_EXPORT_ITEM] })
    }
    return groups
  }
  return [{ key: 'sections', title: '档案板块', items: [...SECTION_ITEMS, RESUME_ITEM, CHANGE_ITEM] }]
}
