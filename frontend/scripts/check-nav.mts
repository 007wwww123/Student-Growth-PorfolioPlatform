// 菜单口径回归：navGroupsOf 是纯函数，直接断言，不需要浏览器或后端
// 运行：npm run check:nav（tsx 已在 devDependencies，与 smoke:mock 共用）
import assert from 'node:assert/strict'
import { navGroupsOf } from '../src/navMenu'

type Role = Parameters<typeof navGroupsOf>[0]

const flat = (role: Role, grant = false, sysAdmin = false) =>
  navGroupsOf(role, grant, sysAdmin).flatMap((group) => group.items)

const labels = (role: Role, grant = false, sysAdmin = false) =>
  flat(role, grant, sysAdmin).map((item) => item.label)

// ---------------------------------------------------------------------
// 快照一：学生（无系统管理位）——六大板块 + 我的简历 + 变更记录
// ---------------------------------------------------------------------
const stu = labels('STU')
assert.deepEqual(stu, ['基本信息', '学业发展', '兴趣特长', '生活心理', '职业规划', '导师寄语', '我的简历', '变更记录'], '学生菜单应为六大板块 + 我的简历 + 变更记录')
assert.ok(!stu.includes('总览'), '学生不应有总览')
assert.ok(!stu.includes('字段权限配置'), '学生不应有权限配置')

// ---------------------------------------------------------------------
// 快照二：学生持系统管理位——档案板块照旧，末尾多一组「系统管理」
// 不出现总览、审核工作台、批量建档、毕业归档、班级导出：持位只加系统能力
// ---------------------------------------------------------------------
const systemTitles = ['字段权限配置', '字段定义', '学生导入', '组织架构', '账号管理', '临时授权', '审计日志', '数据字典', '解冻审批']
const stuSysAdmin = labels('STU', false, true)
assert.deepEqual(stuSysAdmin, [...stu, ...systemTitles], '学生持位后应为「六大板块 + 变更记录 + 系统管理」')
for (const forbidden of ['总览', '审核工作台', '批量建档', '毕业归档', '班级导出', '班级台账']) {
  assert.ok(!stuSysAdmin.includes(forbidden), `学生持位后不应出现「${forbidden}」`)
}
assert.equal(navGroupsOf('STU', false, true).length, 2, '学生持位后应只有两组')
assert.equal(navGroupsOf('STU', false, true)[1].title, '系统管理', '新增分组标题应为系统管理')
// 变更记录仍在原分组里：系统管理组不应重复它
assert.equal(stuSysAdmin.filter((label) => label === '变更记录').length, 1, '变更记录不应重复出现')

// ---------------------------------------------------------------------
// 快照三：辅导员持位——现有辅导员菜单 + 系统管理，两组并存
// 学生导入/变更记录已在原分组，系统管理组按路径去重，不再重复
// ---------------------------------------------------------------------
const cou = labels('COU')
assert.ok(cou.includes('总览') && cou.includes('审核工作台'), '辅导员应有总览与审核')
assert.ok(cou.includes('班级台账'), '辅导员应有班级台账')
assert.ok(cou.includes('批量建档') && cou.includes('毕业归档') && cou.includes('学生导入'), '辅导员应有档案管理与导入入口')
assert.ok(!cou.includes('字段权限配置'), '辅导员不应有权限配置')
assert.equal(cou.length, 14, `辅导员菜单应为 14 项，实际 ${cou.length}`)

const couSysAdmin = labels('COU', false, true)
// 系统管理组共 10 项（含「变更记录」占位），其中学生导入与变更记录已在辅导员原菜单里，去重后新增 8 项
assert.equal(couSysAdmin.length, cou.length + 8, '辅导员持位后应多出系统管理（去掉与导入、变更记录重复的两项）')
for (const title of systemTitles) {
  assert.ok(couSysAdmin.includes(title), `辅导员持位后应包含「${title}」`)
}
assert.ok(couSysAdmin.includes('班级台账') && couSysAdmin.includes('批量建档'), '持位不改变辅导员的业务菜单')
assert.equal(navGroupsOf('COU', false, true).length, navGroupsOf('COU').length + 1, '辅导员持位后应多出一组')

// ---------------------------------------------------------------------
// 快照四：收回管理位——与学生无位逐字节一致（不能留下任何系统入口）
// ---------------------------------------------------------------------
assert.deepEqual(labels('STU', false, false), stu, '收回后学生菜单应回到改造前的样子')
assert.equal(navGroupsOf('STU', false, false).length, navGroupsOf('STU').length, '收回后分组数也应回到 1')
assert.ok(!labels('COU', false, false).includes('字段权限配置'), '收回后辅导员不应再有系统管理入口')

// ---------------------------------------------------------------------
// 管理员：持位（迁移后所有历史 ADMIN）行为与改造前一致，但不出现六大板块入口
// ---------------------------------------------------------------------
const adminGranted = labels('ADMIN', true, true)
assert.ok(adminGranted.includes('总览') && adminGranted.includes('审核工作台'), '持授权管理员应有总览与审核')
assert.ok(adminGranted.includes('班级台账'), '持授权管理员应有班级台账')
assert.ok(adminGranted.includes('字段权限配置'), '持授权管理员应有权限配置')
assert.ok(adminGranted.includes('组织架构') && adminGranted.includes('账号管理') && adminGranted.includes('字段定义') && adminGranted.includes('学生导入'), '持授权管理员应有字段定义、导入与组织账号管理')
assert.ok(!adminGranted.includes('批量建档') && !adminGranted.includes('毕业归档'), '管理员不应有建档/归档')
// 管理员界面只去掉侧边栏的六大板块入口；板块路由与审核详情仍可通过 URL 访问
for (const section of ['基本信息', '学业发展', '兴趣特长', '生活心理', '职业规划', '导师寄语']) {
  assert.ok(!adminGranted.includes(section), `管理员菜单不应出现「${section}」入口`)
  assert.ok(stu.includes(section) && cou.includes(section), `学生/辅导员的「${section}」入口必须保留`)
}
assert.equal(adminGranted.length, 13, `持授权管理员菜单应为 13 项，实际 ${adminGranted.length}`)
assert.equal(navGroupsOf('ADMIN', true, true).length, 3, '持授权管理员应为三组：总览 / 审核 / 系统管理')

// 无授权管理员：只剩系统管理（其余入口必然 403 或空视图，不能出现死链）
const adminNoGrant = labels('ADMIN', false, true)
assert.deepEqual(adminNoGrant, ['字段权限配置', '字段定义', '学生导入', '组织架构', '账号管理', '临时授权', '审计日志', '变更记录', '数据字典', '解冻审批'], '无授权管理员应只剩系统管理')
assert.ok(!adminNoGrant.includes('班级台账'), '无授权管理员不应有班级台账（无业务数据权限）')
assert.equal(navGroupsOf('ADMIN', false, true).length, 1, '无授权管理员应只有一组')
assert.equal(navGroupsOf('ADMIN', false, true)[0].title, '系统管理', '分组标题应为系统管理')

// 管理位被收回的管理员：没有任何可用页面，菜单留空，由路由守卫送 /forbidden
assert.deepEqual(navGroupsOf('ADMIN', false, false), [], '收回管理位的管理员不应看到任何入口')

// 查阅员：总览 + 全院学生 + 六大板块，全部只读入口；没有审核/建档/归档/台账/系统管理
const viewer = labels('VIEWER')
assert.deepEqual(viewer, ['总览', '全院学生', '基本信息', '学业发展', '兴趣特长', '生活心理', '职业规划', '导师寄语'], '查阅员菜单应为总览 + 全院学生 + 六大板块')
assert.ok(!viewer.includes('审核工作台'), '查阅员不应有审核工作台')
assert.ok(!viewer.includes('批量建档') && !viewer.includes('毕业归档'), '查阅员不应有建档/归档写入口')
assert.ok(!viewer.includes('字段权限配置') && !viewer.includes('账号管理'), '查阅员不应有系统管理入口')
assert.equal(viewer.length, 8, `查阅员菜单应为 8 项，实际 ${viewer.length}`)
assert.equal(navGroupsOf('VIEWER').length, 3, '查阅员菜单应分为三组')

// 所有菜单项路径唯一且以 / 开头，避免两个入口指向同一页导致高亮冲突
for (const [role, grant, sysAdmin] of [
  ['STU', false, false],
  ['STU', false, true],
  ['COU', false, false],
  ['COU', false, true],
  ['ADMIN', true, true],
  ['ADMIN', false, true],
  ['VIEWER', false, false],
] as const) {
  const paths = flat(role, grant, sysAdmin).map((item) => item.to)
  assert.equal(new Set(paths).size, paths.length, `${role}(grant=${grant},sysAdmin=${sysAdmin}) 菜单路径重复：${paths.join(',')}`)
  for (const path of paths) {
    assert.ok(path.startsWith('/'), `${role} 菜单路径应以 / 开头：${path}`)
  }
}

console.log('PASS  快照一 · 学生无位：六大板块 + 我的简历 + 变更记录')
console.log('PASS  快照二 · 学生持位：档案板块不变，追加九项系统管理，无总览/审核/建档/台账')
console.log('PASS  快照三 · 辅导员持位：现有 14 项 + 系统管理（去重后 8 项），共 22 项')
console.log('PASS  快照四 · 收回后：与学生无位逐字节一致，系统管理入口消失')
console.log('PASS  持授权管理员：总览 + 审核 + 十项系统管理（含台账），共 13 项，不含六大板块入口')
console.log('PASS  无授权管理员：仅十项系统管理，无死链')
console.log('PASS  查阅员：总览 + 全院学生 + 六板块，共 8 项且无写入口')
console.log('PASS  菜单路径唯一且为绝对路径')
console.log('\n合计 8 项，失败 0 项')
