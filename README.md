# 学生成长档案平台

> 把学生在校期间的六类成长记录，统一沉淀为可查、可审、可追溯的电子档案。

![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.12-6DB33F)
![JDK](https://img.shields.io/badge/JDK-17-007396)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.7-1E90FF)
![Vue](https://img.shields.io/badge/Vue-3.5-42B883)
![Vite](https://img.shields.io/badge/Vite-5.4-646CFF)
![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1)
![Redis](https://img.shields.io/badge/Redis-7-DC382D)
![Status](https://img.shields.io/badge/Status-功能完成%2C待UAT-orange)

---

## 一、项目目标

学院原有的学生成长档案分散在 Excel 与纸质材料中，口径不统一、过程不可追溯、数据不可复用。一期把「一名学生从账号开通到档案归档」这条链路线上化，范围收敛在六件事：

1. **六个板块统一建模**：基本信息、学业发展、兴趣特长、生活心理、职业规划、导师寄语，各自独立成块，可分别填写、分别提交、分别审核。
2. **字段由配置驱动**：板块字段不写死在代码和页面里，后端按字段定义表下发，前端跟着渲染，增减字段不需要改两端代码。
3. **状态可管**：草稿 → 已提交 → 已通过 → 已归档，可退回重提，每一步可追溯。
4. **响应结构统一**：所有接口返回同一种包装，业务原因由业务码表达，前端不必逐接口写异常处理。
5. **问题可定位**：每个响应带 `traceId`，与后端日志一一对应，用户报障时能直接查到那一次请求。
6. **前后端可并行**：以 `openapi.yaml` 为契约，前端可先用 mock 跑页面，后端按契约补实现，互不阻塞。

> 当前处于**功能完成、待验收**阶段：六个板块、审核闭环、权限与组织账号、导入导出、审计与通知等模块均已落地，Flyway、五容器 compose、CI 与压测基线也已就位；剩余完整安全扫描、MinIO 备份恢复演练与三方 UAT 签字。详见「八、当前进度」。

## 二、整体架构

```
[浏览器]
   │  HTTP  /api/*
   ▼
[Vue 3 单页应用  frontend/  :5173]
   │  axios  baseURL=/api（默认直连后端；只有 VITE_USE_MOCK=true 时才被 MSW 拦截）
   │  Vite 开发代理 → 127.0.0.1:8080（路径不重写）
   ▼
[Spring Boot 3.2  backend/  :8080] ──JDBC──▶ [MySQL 8]
   │
   └──Redis 7（令牌吊销名单；Redis 不可用时 fail-open）

契约：openapi.yaml（两端都以此为准）
```

四点需要说明：

- **浏览器只与 `/api` 通信**，不直连数据库。后端 `context-path` 就是 `/api`，前端开发代理原样转发，不做路径重写。
- **`openapi.yaml` 是唯一契约**，字段名、错误码、分页、鉴权头都写在这里，共 110 条路径。契约一改，前端 mock 与后端 DTO 必须同步。
- **Redis 已在用**：登出时把令牌 `jti` 写入吊销名单（TTL 为剩余有效期）；Redis 不可用时放行不阻断业务，令牌最多活到自然过期。
- **MinIO 容器已编排但后端尚未接入**：附件当前落本地私有目录（`FILE_DIR`），MinIO 预留给后续备份/对象存储演练。

## 三、仓库结构

前后端同仓，两端各占一个顶层目录：`backend/` 是独立 Maven 工程，`frontend/` 是独立 npm 工程。根目录只放**不属于任何一端**的共享文件：项目总览、接口契约、本地编排与跨端脚本。

```
Student-Growth-PorfolioPlatform/
├── backend/                 # 后端（独立 Maven 工程，构建与 IDE 导入都以这里为根）
│   ├── pom.xml              # Spring Boot 3.2.12，单模块
│   ├── src/
│   │   ├── main/java/com/college/growth/   # 业务模块 + 平台公共层（见第五节）
│   │   ├── main/resources/                 # application.yml、Flyway 迁移、建表脚本、Mapper XML
│   │   └── test/java/                      # 63 个测试类
│   ├── Dockerfile
│   └── README.md            # 后端说明：职责、分层、接口、配置、命令
├── frontend/                # 前端（独立 npm 工程）
│   ├── src/                 # 页面、路由、请求封装、mock
│   ├── scripts/             # mock 冒烟与菜单回归
│   ├── Dockerfile
│   ├── nginx.conf           # 生产托管 + /api 反代
│   └── README.md            # 前端说明：职责、页面、依赖、命令
├── scripts/                 # 跨端工程脚本：契约对齐、Flyway 基线、压测、安全与权限冒烟
├── .github/workflows/ci.yml # CI：后端测试 / 前端检查 / compose 校验 / API drift
├── openapi.yaml             # 接口契约（OpenAPI 3.0.3，两端共用）
├── docker-compose.yml       # 五容器编排：mysql / redis / minio / backend / frontend(nginx)
├── .env.example             # compose 环境变量样例
├── AGENT.md                 # 项目级开发指南（给协作方/AI 助手的入口说明）
└── README.md                # 本文件：项目总览
```

| 位置 | 内容 | 详细说明 |
|---|---|---|
| `backend/` | 后端代码（382 个主代码类、33 个 Controller、63 个测试类） | [backend/README.md](backend/README.md) |
| `frontend/` | 前端代码（29 条路由、112 项 mock 断言） | [frontend/README.md](frontend/README.md) |
| `openapi.yaml` | 接口契约（110 条路径） | 用编辑器或 Swagger 系工具打开 |
| `scripts/` | 契约对齐、Flyway 基线、压测与安全冒烟 | 见「七、构建与验证」 |

这样划分的原因：两端各有独立的构建系统与依赖清单（Maven / npm），把后端构建文件放在根目录会让「根目录」既是项目根又是后端工程根，IDE 导入和 `mvn` 执行的位置都容易搞混。分开后，一个人只需打开自己那一端的目录或构建文件。

> `docker-compose.yml` 与 `openapi.yaml` 留在根目录：前者是本地基础设施（不属于后端代码），后者是两端共享的契约，放进任一端都会让另一端产生「要去别人目录取文件」的依赖。

## 四、前后端关系

| 维度 | 后端 | 前端 |
|---|---|---|
| 技术栈 | Spring Boot 3.2.12 + MyBatis-Plus 3.5.7 | Vue 3.5 + Vite 5.4 + TypeScript 5.6 |
| 端口 | `8080`（`SERVER_PORT` 可改） | `5173`（Vite 默认）；生产由 Nginx 监听 `80` |
| 接口前缀 | `context-path: /api` | `baseURL: /api`，开发代理转发至 8080 |
| 数据来源 | MySQL（业务数据）+ Redis（令牌吊销） | 后端接口；仅 `VITE_USE_MOCK=true` 时走 MSW mock |
| 契约依据 | `openapi.yaml` | `openapi.yaml`（mock 与请求封装均按它写） |
| 统一响应 | `Result`：`code / message / traceId / timestamp / data / details` | `request<T>()` 解包，失败抛 `ApiError` |

一次请求的链路：

```
页面组件 → api/*.ts → api/http.ts（axios，baseURL=/api）
        → Vite 代理 → Controller → Service → Mapper → MySQL
        ← Result 包装 ← ApiError 或 data ← 页面渲染
```

开发期默认 `VITE_USE_MOCK=false`：请求经 Vite 代理打到真实后端，链路与生产一致。若要脱离后端只看页面，在 `.env.local` 写 `VITE_USE_MOCK=true`（该文件不提交），请求就在浏览器内被 MSW 拦截。mock 只覆盖登录、六板块、审核、建档、归档、完成度、看板、权限矩阵等早期模块，账号/组织/导入/字典/审计等新模块没有 mock，且 mock 令牌不是 JWT，真实后端一律 401。

> **不要在后端已启动时开着 mock 登录**，否则 mock 未覆盖的接口会穿透到后端被拒，表现为「登录成功却立刻退回登录页」。

## 五、功能模块

后端按业务域分包，接口前缀与前端路由一一对应：

| 模块 | 包 | 能力 |
|---|---|---|
| 六大板块 | `basic` `academic` `interest` `life` `career` `mentor` | 字段驱动表单、保存/提交/撤回、待确认区、敏感字段明文、导师时间线与更正 |
| 公共审核 | `review` | 待审列表、通过/退回、五状态机、双日志，六板块共用 |
| 登录鉴权 | `auth` | 账号密码换 JWT、当前用户、登出、修改密码、首次登录强制改密 |
| 字段配置 | `config/field` `permission` | 字段定义增改、字段级编辑权限矩阵、恢复默认 |
| 组织与账号 | `org` `account` | 学院/专业/班级、辅导员绑定、账号开通/停用/重置/角色、按班批量开通 |
| 学生与建档 | `student` `enroll` `importer` | 学生下拉、批量建档、xlsx 模板导入（预览/部分成功/错误回执；模板按账号生成、班级编码下拉） |
| 学业成果 | `academic/record` | 成绩轨迹、证书、竞赛科研、认定与导入 |
| 归档与解冻 | `archive` `completion` | 批量归档、完成标记、归档解冻审批、导师归档后更正 |
| 导出与文件 | `export` `file` | 单人档案 Excel、班级汇总 Excel（敏感列二次确认）、附件上传下载 |
| 过程留痕 | `change` `audit` | 变更记录与申诉、审计日志、登录日志 |
| 运营支撑 | `dict` `notification` `grant` `ledger` `dashboard` | 数据字典、站内通知、临时授权、班级台账、首页看板 |

前端路由共 28 条：登录、改密、总览、六大板块、审核列表/详情、班级台账、批量建档、毕业归档、变更记录、班级导出，以及系统管理下的字段权限、字段定义、学生导入、组织架构、账号管理、临时授权、解冻审批、数据字典、审计日志；另有 403 与 404 兜底页。菜单按「角色 + 临时授权 + 系统管理位」计算（管理员界面不显示六大板块入口，板块页仍可直接访问），路由守卫同步拦截手输 URL。

**角色之上还有两个可授予的位**（`sys_user.sys_admin` / `super_admin`）：系统管理位决定是否出现「系统管理」菜单与能否调用系统管理接口，**不改变任何业务数据范围与字段级权限**；最高权限全系统唯一，只有它能授予/收回系统管理位、转交最高权限。历史 `ADMIN` 账号在 `V12` 迁移时自动获得两个位，行为与改造前一致。交接给学院维护时的授予、收回、转交流程与自救脚本见 [功能说明.md](功能说明.md) 第 2.5 节。

### SIS 基础字段物化与存量回填

学生导入（`importer`）与批量建档（`enroll`）创建档案后，会按 `arc_field_def.source = 'SIS'` 把学籍主数据写入 `arc_profile_item`，随后刷新该档案完成度：只补空缺、不覆盖已有值，身份证写 `enc:v1:` 密文，派生字段（如 `majorId`）不落库。变更日志按档案一次批量写入；导入回执里物化失败会以「基础字段物化失败：…」与学号重复区分。

该逻辑只对新建档案生效，修复前已存在的空白档案不会被自动补齐。存量数据用管理员端点补齐：

```bash
# 默认 http://127.0.0.1:8080/api，BASE_URL 需带 /api 前缀
ADMIN_USER=admin ADMIN_PASSWORD='***' ./deploy/backfill-basic-fields.sh
# 只补指定板块；SECTION=ALL 表示六板块
SECTION=BASIC PAGE_SIZE=200 ./deploy/backfill-basic-fields.sh
```

对应接口 `POST /api/admin/maintenance/profile-materialize/backfill?section=BASIC&pageSize=200`，仅持系统管理位（`sys_admin`）的账号可调用；按主键分页、逐档案独立事务，跳过 `LOCKED` 归档档案，幂等可重复执行，结果写入审计日志（`COMPLETION / PROFILE / SYNC`）。回执字段：`scannedProfiles / updatedProfiles / unchangedProfiles / writtenFields / failedProfiles / failures / elapsedMs`。

### 学生导入模板与班级下拉

学生导入模板（`GET /api/admin/import/students/template`）按当前登录账号动态生成，可导入班级以**可查看班级**为界：`ADMIN` 角色的「班级编码」下拉含全部启用班级；辅导员的只含本人绑定且启用的班级，**持系统管理位（`sys_admin`）也不例外**（该位只加系统能力，不扩大业务数据范围，否则会出现“导入成功、打开却 403”）；其他角色不能导入。账号没有可导入班级时不安装下拉，并在「填写说明」第 6 行提示先在班级台账绑定或启用班级。跨班导入统一由管理员执行，新辅导员由管理员开通账号并在班级台账绑定班级。

实现上使用隐藏 sheet「班级清单」+ 命名区域 `IMPORT_CLASS_CODES` 作为数据验证来源（Excel 内联列表公式上限 255 字符，班级多了会被截断），下拉覆盖 `G2:G2001`，与模板 2000 行上限一致。下拉只是输入引导：预览与执行仍校验班级存在、已启用以及辅导员归属，粘贴或旧模板绕过下拉同样会被拒。

## 六、运行要求与启动方式

### 环境要求

| 依赖 | 版本 | 用途 |
|---|---|---|
| JDK | 17 | 后端编译与运行 |
| Maven | 3.9+ | 构建；IDEA 内置 Maven 亦可 |
| Node.js | 18+（实测 22.x） | 前端构建与开发服务器 |
| npm | 9+ | 随 Node 安装 |
| Docker | 可选 | 一键起 MySQL / Redis / MinIO，或整栈部署 |

### 方式一：本地开发（推荐）

只起依赖容器，后端与前端在本机跑，便于调试：

```bash
# 1. 起本地依赖（仓库根目录）。不要直接 up 全栈，否则后端容器会占用 8080
docker compose up -d mysql redis minio

# 2. 起后端（backend/ 下执行）
cd backend
mvn spring-boot:run
# 或 IDEA 打开 backend/pom.xml 后运行 GrowthPlatformApplication

# 3. 另开终端，起前端（frontend/ 下执行）
cd frontend
npm install && npm run dev
```

Maven 与 npm 都**不是**在仓库根目录执行：根目录没有 `pom.xml`，也没有 `package.json`。习惯在根目录敲命令的话，可以加 `-f` / `--prefix`：

```bash
mvn -f backend/pom.xml spring-boot:run
npm --prefix frontend run dev
```

| 服务 | 地址 |
|---|---|
| 前端页面 | http://localhost:5173 |
| 后端接口 | http://localhost:8080/api |
| 健康检查 | http://localhost:8080/api/actuator/health |

**只看前端**：跳过第 1、2 步，`cd frontend && npm install` 后，在 `.env.local` 写 `VITE_USE_MOCK=true` 再 `npm run dev`；默认（`false`）仍需要后端在 8080，否则页面会提示网络异常。

**首次启动不需要手工建库**：后端启动时 Flyway 会按 `V1 → V12` 自动建表并写入种子数据，`sys_user` 的演示账号也在其中；`backend/src/main/resources/db/sql/` 下的原始脚本保留给手工初始化与排障，见 [backend/README.md](backend/README.md)。

页面会先跳登录页，用 `2024010101`（学生）/ `cou9001`（辅导员，软件 2401、2402）/ `cou9003`（辅导员，软件 2403）/ `admin0`（无业务授权管理员）或 `admin`（持临时授权，只读），密码统一 `Passw0rd!`（完整清单见 [backend/README.md](backend/README.md)）。种子数据规模为 1 学院 / 2 专业 / 4 班级 / 40 学生 / 3 辅导员。

### 方式二：整栈容器

```bash
cp .env.example .env          # 按需修改口令与密钥
docker compose up -d --build
```

| 入口 | 地址 |
|---|---|
| 页面（Nginx） | http://localhost |
| 接口（经 Nginx 反代） | http://localhost/api |
| 后端直连 | http://localhost:8080/api |
| MinIO 控制台 | http://localhost:9001 |

整栈与本地开发**不要同时启动**：compose 的 `backend` 与 `frontend` 分别占用 8080 和 80，本机再起后端会端口冲突。切换前先 `docker compose down`。

**启用可选的 AI 能力**：在 `.env` 中设置 `AI_ENABLED=true` 与 `AI_API_KEY=<你的密钥>`（可选 `AI_MODEL`），再 `docker compose up -d backend`。未配置时两个 AI 接口返回 `EC-50301`，不影响其它功能。简历/总结会把必要的学生档案或聚合统计发送到该外部模型服务，启用前请先确认学校的数据合规口径。

## 七、构建与验证

### 后端

命令均在 `backend/` 下执行：

| 命令 | 作用 |
|---|---|
| `mvn -q compile` | 仅编译 |
| `mvn spring-boot:run` | 启动服务（默认 8080） |
| `mvn test` | 单元测试：63 个测试类、399 条用例（2 条跳过） |
| `mvn clean package` | 编译 + 测试 + 打包，产物 `target/student-growth-platform.jar` |

### 前端

命令均在 `frontend/` 下执行：

| 命令 | 作用 |
|---|---|
| `npm run dev` | 开发服务器 |
| `npm run build` | 类型检查 + 生产构建，产物 `dist/` |
| `npm run type-check` | 仅类型检查 |
| `npm run smoke:mock` | mock 冒烟，112 项断言 |
| `npm run check:nav` | 菜单口径回归，8 项断言 |

### 工程校验

- **CI**（`.github/workflows/ci.yml`）四个作业：`backend`（`mvn -B test`）、`frontend`（type-check + nav + mock smoke + build）、`compose-config`（`docker compose config`）、`api-drift`（打包 jar 后比对前端调用、契约与 Controller）。
- **契约对齐**：`python scripts/check-api-drift.py --jar backend/target/student-growth-platform.jar`，检查「前端 `src/api` 调用 → 后端映射 → `openapi.yaml` 声明 → jar 内 Controller」四者一致。
- **压测与冒烟**：`scripts/load-test.mjs`（并发压测）、`scripts/perf-smoke.ps1`、`scripts/permission-matrix.ps1`、`scripts/security-smoke.ps1`；脚本默认指向 `http://127.0.0.1:18080/api`，按实际端口传参或改 `$BASE`。
- **数据核对**：`scripts/data-consistency.sql` 检查重复档案、孤儿字段值、跨板块字段等，预期全部为 0。
- **存量回填**：`deploy/backfill-basic-fields.sh` 调管理员回填端点（默认 `SECTION=BASIC`，幂等；`BASE_URL` 需带 `/api`）。

## 八、数据库与迁移

- **Flyway 为唯一建库入口**：`V1__baseline`（脚本 01→29 全量）、`V2__stage_c_schema`（脚本 30）、`V3__auth_session`（脚本 31）、`V4__clear_stale_pending`（脚本 32）、`V5__demo_seed_40_students`（脚本 33），共 31 张业务表。
- **存量库**：`baseline-on-migrate: true` + `baseline-version: 0`，首次启动打基线后继续增量；已发布的迁移不要改，新增变更另起 `V13__*.sql`。
- **手工脚本**：`backend/src/main/resources/db/sql/01–33` 与迁移内容一致，仅用于排障或逐条核对。
- **演示数据**：`07` 学生种子、`09` 账号种子、`03/10/12/30` 字段定义（六板块共 51 个字段）；
  `33`（V5）把规模补到需求 9.3 V6 的 **1 学院 / 2 专业 / 4 班级 / 40 学生 / 3 辅导员**，
  新学生不预置档案，台账显示「未建档」用于演示批量建档。

## 九、当前进度

| 能力 | 状态 |
|---|---|
| 六大板块 | **已完成**：字段定义驱动、字段级权限与脱敏、待确认区、提交/撤回/审核、导师时间线与更正 |
| 登录鉴权与数据范围 | **已完成**：JWT、登出吊销、首次登录强制改密、失败锁定、学生/辅导员/管理员三级范围 |
| 组织、账号与权限点 | **已完成**：学院/专业/班级、辅导员绑定、账号全生命周期、按班批量开通、35 条权限点 |
| 字段定义与权限配置 | **已完成**：字段增改、必填/类型/校验/选项、四档可编辑角色、恢复默认、固定只读保护 |
| 审核与归档 | **已完成**：待审列表、通过/退回、批量建档、批量归档、归档解冻、完成标记重算 |
| 学业成果 | **已完成**：成绩轨迹、证书、竞赛科研、辅导员认定、成绩/证书导入 |
| 导出与附件 | **已完成**：单人档案 Excel（24 小时下载）、班级汇总 Excel（敏感列二次确认）、附件上传下载（10MB，图片/PDF） |
| 过程留痕与运营 | **已完成**：变更记录与申诉、审计/登录日志、站内通知、数据字典、临时授权、班级台账、首页看板 |
| AI 生成（可选） | **已完成（默认关闭）**：学生简历、学院/班级现状总结；服务端脱敏、每日限额与结果缓存，密钥只走环境变量 |
| 契约与 mock | **已完成**：`openapi.yaml` 110 条路径；mock 112 项断言、菜单 8 项断言全部通过 |
| 数据库 | **已完成**：Flyway V1–V12，31 张业务表，六板块 51 个字段 |
| 上线工程 | **部分完成**：五容器 compose、CI 四作业、权限/安全/压测脚本与数据核对脚本已就位；完整安全扫描、MinIO 备份恢复演练、三方 UAT 签字未完成 |

## 十、协作约定

- **分支**：`feature/*` 开发，经 PR 合入 `main`，两人不直推 `main`；`main` 保持可发布。
- **契约变更**：改 `openapi.yaml` 单独提交并在 PR 说明，前端 mock 与后端 DTO 同步改，不允许「先改代码后补契约」。
- **接口对齐检查**：CI 的 `API drift` 作业比对四者；新增或改路径必须同步，任一没对齐 PR 直接红（这类不一致在运行时会表现成 404，若被兜底就成了「系统繁忙」）。
- **提交信息**：`feat|fix|docs|chore(范围): 说明`，正文写清做了什么、怎么验证。
- **一个功能一个 PR**：同一功能的前后端改动放同一个 PR，方便对照契约检查。
- **技术约定**（模块边界、字段校验、错误码、状态机、SQL、脱敏、数据库脚本）见 [backend/README.md](backend/README.md)。
- **前端约定**（字段渲染方式、契约同步、提交前检查）见 [frontend/README.md](frontend/README.md)。
- **目录约定**：根目录只放跨端共享物；新增文档写入对应端的 README，不再新建游离的 `docs/` 目录。

## 十一、开源协议

仓库尚未添加 `LICENSE`，暂按内部项目处理：项目资料密级为「内部 · 限项目组与学院管理人员」，代码与文档未经学院书面同意不得对外分发或用于其他项目。如需开源，须先经学院确认协议类型并补入 `LICENSE`，同时清理真实学生数据与校内账号信息。
