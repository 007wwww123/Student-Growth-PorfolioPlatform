/**
 * 开发环境演示账号（与 db/sql/09_insert_user_seed.sql、34_viewer_readonly_role.sql 一致）。
 *
 * <p>只用于本地联调与验收：登录页可以一键填入，方便评审时切换视角。
 * 管理员演示账号不在登录页列出，避免被直接选择或填入；账号本身仍由后端种子维护。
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
]
