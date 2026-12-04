/**
 * 开发环境演示账号（与 db/sql/09_insert_user_seed.sql、34_viewer_readonly_role.sql 一致）。
 *
 * <p>只用于本地联调与验收：登录页可以一键填入，方便评审时切换视角。
 * 生产环境不加载这份清单（种子脚本本身也要求由管理员初始化并改密）。</p>
 */
export interface DemoAccount {
  username: string
  password: string
  label: string
  /** 角色说明：告诉评审这个账号能做什么、不能做什么 */
  roleNote: string
}

const DEMO_PASSWORD = 'Passw0rd!'

export const DEMO_ACCOUNTS: DemoAccount[] = [
  {
    username: '2024010101',
    password: DEMO_PASSWORD,
    label: '学生 · 李明（软件 2401）',
    roleNote: '学生：填写并提交本人六个板块，只读字段由学校维护',
  },
  {
    username: '2024010301',
    password: DEMO_PASSWORD,
    label: '学生 · 赵敏（电子 2401）',
    roleNote: '学生：填写并提交本人六个板块，只读字段由学校维护',
  },
  {
    username: 'cou9001',
    password: DEMO_PASSWORD,
    label: '辅导员 · 软件 2401/2402',
    roleNote: '辅导员：维护本班学生档案、审核本班提交内容',
  },
  {
    username: 'cou9002',
    password: DEMO_PASSWORD,
    label: '辅导员 · 电子 2401',
    roleNote: '辅导员：维护本班学生档案、审核本班提交内容',
  },
  {
    username: 'viewer9001',
    password: DEMO_PASSWORD,
    label: '查阅员 · 教务处 / 学院领导',
    roleNote: '查阅员（全院只读）：可查看全院学生六个板块全部内容并导出 Excel，不能新增、编辑、删除任何数据',
  },
  {
    username: 'admin',
    password: DEMO_PASSWORD,
    label: '管理员 · 临时只读授权',
    roleNote: '管理员：维护系统配置与权限；持临时授权时只读业务数据',
  },
]
