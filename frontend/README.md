# 学生成长档案平台 · 前端

> Vue 3 + Vite 单页应用，承载六大板块的填写、审核、归档与系统管理。

本目录是前端源码，与 [backend/](../backend/README.md) 中的 Spring Boot 服务配套。项目总览见[根 README](../README.md)，接口契约见 [openapi.yaml](../openapi.yaml)。

## 一、职责与边界

前端负责：

- **六大板块页面**：一板块一路由一视图，展示板块状态、字段值与可编辑性；支持保存、提交与撤回。
- **审核与档案管理**：待审列表/详情、通过/退回、批量建档、毕业归档、班级台账、班级导出。
- **系统管理**：字段权限、字段定义、学生导入、组织架构、账号管理、临时授权、解冻审批、数据字典、审计日志。
- **登录与守卫**：登录、首次登录强制改密、令牌存储、未登录跳登录、角色不足跳 403、401 统一拦截。
- **表单交互**：按后端下发的 `fieldMeta` 渲染表单，做输入提示与就地错误展示。
- **请求封装**：统一按 `Result` 解包，把业务码转成可直接展示的错误。
- **联调支撑**：后端未实现或只想调样式时，用 MSW 提供 mock。

前端**不负责**：业务规则判定（能否编辑、能否提交以 `editable` 与业务码为准）、字段校验的最终裁决（以后端为准）、权限与脱敏（后端在接口层处理）。

## 二、技术栈与依赖

| 项 | 选型 | 声明版本 | 实际锁定 |
|---|---|---|---|
| 框架 | Vue 3（`<script setup>` + TS） | `^3.5.13` | 3.5.46 |
| 路由 | Vue Router | `^4.4.5` | 4.6.5 |
| 请求 | Axios | `^1.7.7` | 1.21.1 |
| 构建 | Vite | `^5.4.10` | 5.4.21 |
| 插件 | `@vitejs/plugin-vue` | `^5.1.4` | 5.2.4 |
| 语言 | TypeScript | `~5.6.3` | 5.6.3 |
| 类型检查 | `vue-tsc` | `^2.1.10` | 2.2.12 |
| Mock | MSW | `^2.4.9` | 2.15.0 |
| 脚本运行 | `tsx`（跑 smoke / nav 测试） | `^4.23.15` | 4.23.15 |

未引入 UI 组件库与状态管理库：样式手写；登录态是「一个令牌 + 一个用户对象」，放 `src/auth/session.ts` 读写 `localStorage` 即可，暂不引入 Pinia。学生 ID 从登录用户或选择器取，不再有跨页常量。

### 环境变量

| 变量 | 位置 | 默认 | 说明 |
|---|---|---|---|
| `VITE_API_BASE_URL` | `.env.development` | `/api` | 接口前缀，与后端 `context-path` 一致 |
| `VITE_USE_MOCK` | `.env.development` | `false` | `false` 直连真实后端；`true` 启用 MSW |
| `VITE_BACKEND_ORIGIN` | 启动时环境变量 | `http://127.0.0.1:8080` | Vite 代理目标，改后端端口时用 |

`.env.development` 需要提交（团队共用的默认开关），`.env.local` 已在根 `.gitignore` 中忽略，用于本机覆盖。

### 构建配置要点（`vite.config.ts`）

- `resolve.alias`：`@` → `src`，与 `tsconfig.json` 的 `paths` 对应。
- `server.port`：`5173`。
- `server.proxy`：`/api` 转发到 `VITE_BACKEND_ORIGIN`，**不重写路径**（后端 context-path 本身就是 `/api`）。

## 三、目录结构

```
frontend/
├── public/
│   └── mockServiceWorker.js   # MSW 拦截脚本，由 npx msw init 生成，随仓库提交
├── scripts/
│   ├── smoke-mock.mts         # mock 冒烟（109 项断言，含鉴权、状态机、错误码）
│   └── check-nav.mts          # 菜单口径回归（8 项断言，按角色 + 临时授权 + 系统管理位）
├── src/
│   ├── api/                   # 按业务域拆分的请求层（28 个文件）
│   │   ├── constants.ts       # 成功码 '0'、接口前缀
│   │   ├── types.ts           # Result / PageResult / 各模块 VO 与枚举
│   │   ├── http.ts            # axios 实例、Bearer 注入、Result 解包、401 跳登录、ApiError
│   │   ├── auth.ts            # 登录 / 当前用户 / 改密 / 登出
│   │   ├── sections.ts        # 六板块详情 / 保存 / 提交 / 撤回 / 待确认 / 明文
│   │   ├── review.ts          # 待审列表 / 通过 / 退回
│   │   ├── profiles.ts        # 批量建档
│   │   ├── archive.ts         # 归档名单 / 批量归档
│   │   ├── unfreeze.ts        # 解冻申请与审批
│   │   ├── completion.ts      # 完成标记
│   │   ├── dashboard.ts       # 首页看板
│   │   ├── ledger.ts          # 班级台账
│   │   ├── students.ts        # 学生下拉
│   │   ├── permission.ts      # 字段权限矩阵
│   │   ├── fields.ts          # 字段定义
│   │   ├── org.ts             # 学院 / 专业 / 班级
│   │   ├── account.ts         # 账号管理
│   │   ├── import.ts          # 学生导入
│   │   ├── records.ts         # 学业成果与导入
│   │   ├── export.ts          # 单人档案 Excel 导出
│   │   ├── classExport.ts     # 班级 Excel 导出
│   │   ├── files.ts           # 附件
│   │   ├── changes.ts         # 变更记录与申诉
│   │   ├── audit.ts           # 审计 / 登录日志
│   │   ├── dicts.ts           # 数据字典
│   │   ├── notifications.ts   # 站内通知
│   │   ├── tempGrants.ts      # 临时授权
│   │   └── mentor.ts          # 导师谈话记录与更正
│   ├── auth/
│   │   ├── session.ts         # 令牌与用户的读写、过期判定、角色判断
│   │   ├── accounts.ts        # 演示账号清单（仅登录页一键填入用）
│   │   └── studentScope.ts    # 教师选学生、切换时丢弃过期响应
│   ├── components/
│   │   ├── FieldList.vue      # 按 fieldMeta 渲染字段（编辑态与只读态共用）
│   │   ├── PendingHint.vue    # 待确认区（旧值 → 新值）
│   │   ├── DecisionDialog.vue # 审核通过 / 退回弹窗
│   │   ├── PageHeader.vue     # 内容页统一页头
│   │   ├── NotificationBell.vue # 顶部通知铃铛
│   │   ├── StudentScopeBar.vue  # 辅导员选学生条
│   │   ├── StudentScopeEmpty.vue# 未选学生时的占位
│   │   └── layout/            # AppSideMenu / AppTopBar / AppIcon
│   ├── mocks/
│   │   ├── data.ts            # 内存数据 + 账号、权限与状态机模拟
│   │   ├── handlers.ts        # 登录与业务接口的 mock 实现
│   │   └── browser.ts         # Service Worker 启动
│   ├── router/index.ts        # 28 条路由，含登录、角色、改密与授权守卫
│   ├── navMenu.ts             # 按「角色 + 临时授权 + 系统管理位」计算侧边菜单
│   ├── views/
│   │   ├── LoginView.vue / ChangePasswordView.vue / ForbiddenView.vue / NotFoundView.vue
│   │   ├── HomeView.vue       # 总览 / 学生端入口
│   │   ├── SectionShell.vue   # 板块页公共外壳
│   │   ├── EnrollView.vue / ArchiveView.vue / ChangeLogView.vue
│   │   ├── sections/          # 六个板块视图 + 学业成果面板
│   │   ├── review/            # 待审列表与审核详情
│   │   ├── ledger/            # 班级台账
│   │   └── admin/             # 权限、字段、导入、组织、账号、授权、解冻、字典、审计、班级导出
│   ├── fieldMeta.ts           # fieldMeta → 控件映射、表单值铺装、待确认条目类型
│   ├── sectionMeta.ts         # 板块名称、兜底字段、状态文案、学年推算
│   ├── assets/main.css        # 全局样式与状态标签配色
│   ├── App.vue                # 布局、侧边菜单、顶部栏、页脚
│   ├── main.ts                # 入口：先初始化 mock，再挂载
│   └── env.d.ts               # 环境变量与 .vue 模块类型
├── .env.development
├── index.html
├── package.json
├── tsconfig.json
├── vite.config.ts
├── nginx.conf                 # 生产托管 + /api 反代到 backend:8080
├── Dockerfile                 # Node 构建 + Nginx 运行
└── README.md
```

## 四、路由与菜单

### 路由（27 条）

| 路径 | 名称 | 组件 | 角色 | 说明 |
|---|---|---|---|---|
| `/login` | `login` | `LoginView.vue` | 公开 | 登录页，`meta.public` |
| `/change-password` | `change-password` | `ChangePasswordView.vue` | 登录即可 | 首次登录未改密时只能停在这里 |
| `/` | `home` | `HomeView.vue` | 登录 | 教师/管理员看板；学生自动跳 `/sections/basic` |
| `/sections/basic` | `section-basic` | `sections/BasicSectionView.vue` | 登录 | 基本信息 |
| `/sections/academic` | `section-academic` | `sections/AcademicSectionView.vue` | 登录 | 学业发展（含成果面板） |
| `/sections/interest` | `section-interest` | `sections/InterestSectionView.vue` | 登录 | 兴趣特长 |
| `/sections/life` | `section-life` | `sections/LifeSectionView.vue` | 登录 | 生活心理 |
| `/sections/career` | `section-career` | `sections/CareerSectionView.vue` | 登录 | 职业规划 |
| `/sections/mentor` | `section-mentor` | `sections/MentorSectionView.vue` | 登录 | 导师寄语 |
| `/review` | `review-list` | `review/ReviewListView.vue` | COU / ADMIN | 审核工作台 |
| `/review/:code/:studentId` | `review-detail` | `review/ReviewDetailView.vue` | COU / ADMIN | 审核详情与完成标记 |
| `/ledger` | `ledger-list` | `ledger/LedgerView.vue` | COU / ADMIN | 班级台账 |
| `/changes` | `changes` | `ChangeLogView.vue` | STU / COU / ADMIN | 变更记录与申诉 |
| `/enroll` | `enroll` | `EnrollView.vue` | COU | 批量建档 |
| `/archive` | `archive` | `ArchiveView.vue` | COU | 毕业归档 |
| `/class-export` | `class-export` | `admin/ClassExportView.vue` | COU | 班级汇总 Excel（敏感列导出前二次确认） |
| `/admin/permissions` | `admin-permissions` | `admin/PermissionView.vue` | ADMIN | 字段权限配置 |
| `/admin/fields` | `admin-fields` | `admin/FieldDefView.vue` | ADMIN | 字段定义 |
| `/admin/import` | `admin-import` | `admin/StudentImportView.vue` | COU / ADMIN | 学生导入 |
| `/admin/org` | `admin-org` | `admin/OrgView.vue` | ADMIN | 组织架构 |
| `/admin/accounts` | `admin-accounts` | `admin/AccountView.vue` | ADMIN | 账号管理 |
| `/admin/temp-grants` | `admin-temp-grants` | `admin/TempGrantView.vue` | ADMIN | 临时授权 |
| `/admin/unfreeze` | `admin-unfreeze` | `admin/UnfreezeView.vue` | ADMIN | 解冻审批 |
| `/admin/dicts` | `admin-dicts` | `admin/DictView.vue` | ADMIN | 数据字典 |
| `/admin/audit` | `admin-audit` | `admin/AuditView.vue` | ADMIN | 审计与登录日志 |
| `/forbidden` | `forbidden` | `ForbiddenView.vue` | 登录 | 角色不足落地页 |
| `/:pathMatch(.*)*` | `not-found` | `NotFoundView.vue` | 公开 | 404 |

路由按板块拆分组件（而不是一个通用页取参数），两人各自负责的板块落在不同文件，改动不冲突。审核详情以板块编码为参数，六个板块共用一套页面。

### 菜单（`navMenu.ts`）

| 角色 / 能力位 | 菜单 |
|---|---|
| 学生（无管理位） | 档案板块 ×6 + 变更记录（7 项） |
| 学生 + 系统管理位 | 档案板块 ×6 + 变更记录 + 系统管理 ×9（字段权限、字段定义、学生导入、组织架构、账号管理、临时授权、审计日志、数据字典、解冻审批），共 16 项；**没有**总览、审核、建档、归档、台账 |
| 辅导员（无管理位） | 总览 + 六板块 + 审核（审核工作台 / 班级台账 / 变更记录）+ 档案管理（批量建档 / 毕业归档 / 学生导入 / 班级导出），共 14 项 |
| 辅导员 + 系统管理位 | 现有 14 项 + 系统管理（去掉与学生导入、变更记录重复的两项后新增 8 项），共 22 项 |
| 管理员（`tempGrant=true`） | 总览 + 审核（审核工作台 / 变更记录）+ 系统管理 ×10（含台账），共 13 项；**不含六大板块入口** |
| 管理员（`tempGrant=false`） | 仅系统管理 ×10 |
| 管理员（管理位已收回） | 空菜单：没有任何可用页面，守卫直接送 `/forbidden` |
| 查阅员 | 总览 + 全院学生 + 六板块（8 项） |

「系统管理」组按路径去重：学生持位时变更记录留在原分组、辅导员持位时学生导入留在「档案管理」，不会重复出现同一入口。

**管理员界面不出现「六大板块」入口**：管理员的职责是配系统与审流程，不写档案内容；需要看学生档案时走审核详情或直接访问板块页。这里只去掉侧边栏的六个入口，`/sections/*` 路由、页面与审核详情跳转都不动，手输 URL 照常可用。

无授权管理员默认没有业务数据权限：看板、待审列表、台账返回 `EC-40302`，板块详情只回空视图，因此菜单里不出现这些入口；路由守卫同步拦截手输 URL，统一送到 `/admin/permissions`。字段权限、组织、账号等系统管理能力不接触档案内容，无授权也保留。

**系统管理位不是角色**：系统管理相关路由除 `meta.roles` 外还带 `meta.sysAdmin: true`，守卫按「角色在名单内 **或** 持管理位」放行（没有伪造 `SYS_ADMIN` 角色串）。审核、台账、建档、归档这些业务页没有该标记，持位学生照旧被拒；`ADMIN && !tempGrant` 的兜底重定向只对基础角色是 `ADMIN` 的账号生效，持位学生不会被踢到 `/admin/permissions`，登录后仍落在 `/sections/basic`。

### 登录与守卫

`router.beforeEach` 依次判定：

1. **登录**：目标路由非 `public` 且 `isLoggedIn()` 为假 → 跳 `/login?redirect=<原路径>`；
2. **首次改密**：`mustChangePassword=true` 时除改密页外一律拦回 `/change-password`（服务端同样有 `EC-40305`）；
3. **已登录访问登录页** → 回总览；
4. **角色**：目标路由有 `meta.roles` 且当前角色不在其中（且未持 `meta.sysAdmin` 要求的系统管理位）→ 跳 `/forbidden`（不静默跳首页）；
5. **学生首页**：`home` 对 `STU` 重定向到 `section-basic`；
6. **无授权管理员**：访问 `home` / `section-*` / `review*` / `ledger*` → 送到 `/admin/permissions`；管理位已被收回的管理员没有任何可用页，直接送 `/forbidden`。

令牌存 `localStorage`（`growth.token` / `growth.user`），读出时留 30 秒余量判定过期。`api/http.ts` 的请求拦截器统一注入 `Authorization: Bearer <token>`；响应 401 且不是登录接口时清会话并跳登录页，其余错误抛 `ApiError` 交给页面展示。`redirect` 只接受站内路径，防开放跳转。

## 五、页面与组件

| 组件 | 类型 | 作用 |
|---|---|---|
| `App.vue` | 布局 | 侧边菜单 + 顶部栏（通知铃铛、当前用户、退出）+ `<RouterView>`；登录页隐藏整套导航 |
| `HomeView.vue` | 页面 | 辅导员/持授权管理员看进度看板；学生看六板块入口 |
| `SectionShell.vue` | 板块外壳 | 加载详情、渲染表单、保存/提交/撤回、退回理由、待确认提示、自动保存 |
| `sections/*View.vue` | 六个板块页 | 把 `code` 传给 `SectionShell`；板块特有交互在本文件扩展（如学业成果面板） |
| `FieldList.vue` | 字段渲染 | 按 `fieldMeta` 渲染控件；学生编辑态与审核只读态共用，敏感字段带「查看完整」 |
| `PendingHint.vue` | 待确认区 | 旧值 → 新值对比；学生只读，辅导员可确认 / 驳回 |
| `DecisionDialog.vue` | 弹窗 | 审核通过（意见可空）与退回（理由 ≥10 字），前端先校验一次 |
| `PageHeader.vue` | 公共 | 内容页统一标题、说明与操作区 |
| `NotificationBell.vue` | 公共 | 未读数轮询、已读 / 全部已读 |
| `StudentScopeBar.vue` | 公共 | 辅导员选择学生、切换时防串号 |
| `StudentScopeEmpty.vue` | 公共 | 未选学生时的占位与引导 |
| `review/*` | 页面 | 待审列表（状态页签 + 板块 + 学年筛选）与审核详情 |
| `ledger/LedgerView.vue` | 页面 | 本班台账：学生 × 六板块状态、完成率、待办入口 |
| `admin/*` | 页面 | 系统管理的十个页面 |

### 表单渲染机制

页面**不硬编码表单字段**，字段清单由服务端 `fieldMeta` 下发（`arc_field_def` 是唯一真源）：

- 每个字段带 `key / fieldName / fieldType / required / options / sensitive / editable / pendingConfirm`。
- `fieldMeta.ts` 把 `fieldType` 映射为控件（TEXT→输入框、SELECT/RADIO→下拉、MULTI_SELECT→多选、FILE→附件），并按 `editable` 决定只读与提示文案。
- 字段值取自接口返回的 `fields`，保存时只提交 `editable=true` 且非 FILE 的字段，信封结构 `{ academicYear, fields }`。
- `sectionMeta.ts` 只作为接口未下发 `fieldMeta` 时的渲染兜底与模块导航数据，不是字段的第二份真源。

### 数据流

```
HomeView / SectionShell / ReviewListView / EnrollView / ArchiveView / LedgerView / admin/*
  → api/*.ts（按业务域拆分）
  → api/http.ts（axios，baseURL=/api，注入 Authorization: Bearer）
  → Result 解包：code === '0' 返回 data；否则抛 ApiError(code / message / details / traceId)
  → 组件：成功刷新详情；失败按 code 展示提示，details 映射为字段下方红字
  → 401：清会话 + 跳 /login?redirect=<当前路径>（登录接口自身的 401 交给登录页展示）
```

辅导员进板块页先选学生（`students/options`，服务端只返回带班学生），未选择时不发板块请求；切换学生时先清空再按请求序号丢弃过期响应，避免「页头 A、内容 B」的串档。提交/撤回只对学生本人出现。

## 六、开发与构建命令

命令均在 `frontend/` 下执行：

| 命令 | 作用 |
|---|---|
| `npm install` | 安装依赖（首次，或 `package.json` 变更后） |
| `npm run dev` | 启动开发服务器，http://localhost:5173 |
| `npm run build` | `vue-tsc --noEmit` 类型检查 + Vite 生产构建，产物在 `dist/` |
| `npm run type-check` | 仅类型检查，不构建 |
| `npm run preview` | 本地预览 `dist/` 产物 |
| `npm run smoke:mock` | 用 `msw/node` 复跑 mock handlers，校验响应结构、权限与状态机（109 项断言） |
| `npm run check:nav` | 菜单口径回归：学生/学生持位/辅导员/辅导员持位/管理员/查阅员的可见项，收回管理位后回到原样，菜单路径唯一（8 项断言） |

改动 `src/mocks/` 或 `src/api/types.ts` 后建议跑一次 `smoke:mock`，能挡住大部分契约漂移。

## 七、mock 与切换真实接口

默认 `VITE_USE_MOCK=false`，请求经 Vite 代理打到真实后端，链路与生产一致。

需要脱离后端只看页面时：

1. 在 `frontend/.env.local` 写入 `VITE_USE_MOCK=true`（该文件不提交）；
2. 重启 `npm run dev`；`main.ts` 在挂载前启动 Service Worker，`/api/**` 由 `mocks/handlers.ts` 接管。

mock 覆盖：登录 / 当前用户 / 改密 / 登出、六板块详情 / 保存 / 提交 / 撤回、待确认值确认与驳回、敏感字段明文、待审列表（按辅导员班级过滤）、通过 / 退回、完成标记读取与重算、批量建档、批量归档、首页看板、字段权限矩阵、学生下拉、通知（未读数 / 已读 / 全部已读）。

**未覆盖**：组织、账号、学生导入、学业成果导入、数据字典、审计日志、变更申诉、临时授权、解冻审批、台账、单人/班级 Excel 导出、附件。这些页面在 mock 模式下会因请求穿透而报网络错误。

mock 令牌格式为 `mock.<userId>.<role>.<grant>`，不是 JWT，真实后端一律 401；**不要在后端已启动时开着 mock 登录**，否则表现为「登录成功却立刻退回登录页」。mock 的 `EC-40101`、`EC-40104`、`EC-40301`、`EC-40302`、`EC-40303`、`EC-40902`、`EC-40903`、`EC-42202`、`EC-42203` 等错误码与后端保持一致。

### 登录与演示账号

登录页用后端 `/auth/login` 换取令牌；mock 模式下用同一套账号数据模拟。登录页提供 5 个一键填入账号（`src/auth/accounts.ts`），后端种子共 8 个（见 [backend/README.md](../backend/README.md)）：

| 登录名 | 角色 | 用途 |
|---|---|---|
| `2024010101` | 学生 | 填写、提交、撤回本人板块（`studentId=1001`） |
| `2024010301` | 学生 | 电子 2401，用于跨班验证 |
| `cou9001` | 辅导员 | 软件 2401/2402 的待审与审核 |
| `cou9002` | 辅导员 | 电子 2401，用来验证跨班 403 与空列表 |
| `admin` | 管理员 | 持临时授权，只读查看 |
| `admin0` | 管理员 | 无业务授权，验证 `EC-40302`（登录页不提供一键填入） |
| `2024010102` / `2024010201` | 学生 | 仅后端种子，用于班级范围测试 |

密码统一 `Passw0rd!`。清单在 `src/auth/accounts.ts`，与后端 `09_insert_user_seed.sql` 保持一致；**演示账号只用于本地联调，上线前必须删除**。

## 八、注意事项

- **浏览器用 `http://localhost:5173`**。本机 Vite 可能只绑定 `::1`，用 `127.0.0.1` 会连接失败。
- **`node_modules/` 与 `dist/` 不入库**，已在根 `.gitignore` 忽略；不要为了「让同事直接跑」而提交它们。
- **不要硬编码表单字段**。新增字段只在后端加一条 `arc_field_def`；前端只在 `fieldMeta.ts` 补控件映射（新类型时）。
- **契约变更两边同步**。改字段名的顺序：`openapi.yaml` → 后端字段定义/DTO → mock 数据，最后跑 `smoke:mock`。
- **提交前至少跑 `npm run type-check`**；改了 mock 或类型再跑 `smoke:mock`，改了菜单再跑 `check:nav`。
- **登录态存 `localStorage`**，键为 `growth.token` / `growth.user`；学生 ID 从 `getUser().studentId` 或选中的学生取，不要用常量。
- **身份只认令牌**。后端不读 `X-User-*` 请求头，前端也不允许「传个头就换身份」的写法；需要换角色时走退出登录再登录。
- **错误展示分工**：`code` 与 `message` 直接展示，`traceId` 折叠展示供报障，`details` 按字段就位提示。
- **样式为手写**。引入 UI 组件库时先统一 `assets/main.css` 的变量，避免两套主题变量并存。

## 九、扩展指引

- **新增板块**：`sectionMeta.ts` 加板块元数据 → `router/index.ts` 加路由 → `views/sections/` 加视图（复用 `SectionShell`）→ `mocks` 按需补数据。
- **板块特有交互**（证书列表、附件等）：写在对应 `sections/*View.vue` 内，公共外壳 `SectionShell.vue` 保持通用，避免影响其他板块。
- **新增接口**：`src/api/` 下按业务域加函数与类型，同步 `openapi.yaml`；需要 mock 时补 `handlers.ts`。
- **新增菜单/页面**：在 `navMenu.ts` 增加菜单项与 `matchNames`，在 `router/index.ts` 配 `meta.roles`，并补 `check-nav.mts` 的断言。
- **新增全局状态或登录**：先评估是否引入 Pinia；当前登录态已收敛在 `src/auth/session.ts`，令牌注入在 `api/http.ts` 的请求拦截器，**不要在组件里自己拼 `Authorization` 头**。
