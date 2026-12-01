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
6. **前后端可并行**：以 `openapi.yaml` 为契约，前端先用 mock 跑页面，后端按契约补实现，互不阻塞。

> 当前处于**功能完成、待验收**阶段：六个板块（基本信息、学业发展、兴趣特长、生活心理、职业规划、导师寄语）均已从建表做到前端页面与审核闭环，工程侧 Flyway、五容器 compose、CI 与压测基线也已就位；剩余安全扫描、MinIO 备份演练与三方 UAT 签字。逐项状态见「六、当前进度」。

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
   └──Redis 7（缓存 / 会话，预留未接）

契约：openapi.yaml（两端都以此为准）
```

三点需要说明：

- **浏览器只与 `/api` 通信**，不直连数据库。后端 `context-path` 就是 `/api`，前端开发代理原样转发，不做路径重写。
- **`openapi.yaml` 是唯一契约**，字段名、错误码、分页、鉴权头都写在这里。契约一改，前端 mock 与后端 DTO 必须同步。
- **两端可独立运行**。前端默认直连真实后端（`VITE_USE_MOCK=false`）；只有在后端没起、只想调页面样式时，才用 `.env.local` 临时打开 `VITE_USE_MOCK=true` 走 MSW mock。后端不启前端也能用 curl 验证接口。

## 三、仓库结构

前后端同仓，两端各占一个顶层目录：`backend/` 是独立 Maven 工程，`frontend/` 是独立 npm 工程。根目录只放**不属于任何一端**的共享文件：项目总览、接口契约、本地依赖编排。

```
Student-Growth-PorfolioPlatform/
├── backend/                 # 后端（独立 Maven 工程，构建与 IDE 导入都以这里为根）
│   ├── pom.xml              # Spring Boot 3.2.12，单模块
│   ├── src/
│   │   ├── main/java/com/college/growth/   # 六大板块 + 平台公共层
│   │   ├── main/resources/application.yml  # 端口、数据源、Redis、Jackson、日志
│   │   └── test/java/                      # 单元测试
│   └── README.md            # 后端说明：职责、分层、接口、配置、命令
├── frontend/                # 前端（独立 npm 工程）
│   ├── src/                 # 页面、路由、请求封装、mock
│   ├── package.json
│   └── README.md            # 前端说明：职责、页面、依赖、命令
├── openapi.yaml             # 接口契约（OpenAPI 3.0.3，两端共用）
├── docker-compose.yml       # 本地依赖：MySQL 8.0.32 + Redis 7（后端使用）
└── README.md                # 本文件：项目总览
```

| 位置 | 内容 | 详细说明 |
|---|---|---|
| `backend/` | 后端代码（80 个主代码类 + 1 个测试类） | [backend/README.md](backend/README.md) |
| `frontend/` | 前端代码 | [frontend/README.md](frontend/README.md) |
| `openapi.yaml` | 接口契约 | 用编辑器或 Swagger 系工具打开 |

这样划分的原因：两端各有独立的构建系统与依赖清单（Maven / npm），把后端构建文件放在根目录会让「根目录」既是项目根又是后端工程根，IDE 导入和 `mvn` 执行的位置都容易搞混，前端同学也要在根目录看到 `pom.xml`、`target/` 这类与自己无关的东西。分开后，一个人只需打开自己那一端的目录或构建文件。

> `docker-compose.yml` 与 `openapi.yaml` 留在根目录：前者是本地基础设施（不属于后端代码），后者是两端共享的契约，放进任一端都会让另一端产生「要去别人目录取文件」的依赖。

## 四、前后端关系

| 维度 | 后端 | 前端 |
|---|---|---|
| 技术栈 | Spring Boot 3.2.12 + MyBatis-Plus 3.5.7 | Vue 3.5 + Vite 5.4 + TypeScript 5.6 |
| 端口 | `8080`（`SERVER_PORT` 可改） | `5173`（Vite 默认） |
| 接口前缀 | `context-path: /api` | `baseURL: /api`，开发代理转发至 8080 |
| 数据来源 | MySQL（业务数据）+ Redis（缓存，预留） | 后端接口；仅 `VITE_USE_MOCK=true` 时走 MSW mock |
| 契约依据 | `openapi.yaml` | `openapi.yaml`（mock 与请求封装均按它写） |
| 统一响应 | `Result`：`code / message / traceId / timestamp / data / details` | `request<T>()` 解包，失败抛 `ApiError` |

一次请求的链路：

```
页面组件 → api/sections.ts → api/http.ts（axios，baseURL=/api）
        → Vite 代理 → Controller → Service → Mapper → MySQL
        ← Result 包装 ← ApiError 或 data ← 页面渲染
```

开发期默认 `VITE_USE_MOCK=false`：请求经 Vite 代理打到真实后端，链路与生产一致。若要脱离后端只看页面，在 `.env.local` 写 `VITE_USE_MOCK=true`（该文件不提交），请求就在浏览器内被 MSW 拦截。

> 注意：mock 令牌形如 `mock.<userId>.<role>.<0|1>`，不是 JWT，真实后端一律 401。**不要在后端已启动时开着 mock 登录**，否则 mock 未覆盖的接口会穿透到后端被拒，表现为「登录成功却立刻退回登录页」。页面代码不区分两种模式。

## 五、运行要求与启动方式

### 环境要求

| 依赖 | 版本 | 用途 |
|---|---|---|
| JDK | 17 | 后端编译与运行 |
| Maven | 3.9+ | 构建；IDEA 内置 Maven 亦可 |
| Node.js | 18+（实测 22.22） | 前端构建与开发服务器 |
| npm | 9+ | 随 Node 安装 |
| Docker | 可选 | 一键起 MySQL / Redis |

### 三步启动

```bash
# 1. 起本地依赖（仓库根目录）
docker compose up -d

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

**首次启动不需要手工建库**：`docker compose up -d`（或 `mvn spring-boot:run`）时 Flyway 会按 `V1 → V3` 自动建表并写入种子数据，`sys_user` 的演示账号也在其中；`backend/src/main/resources/db/sql/` 下的原始脚本保留给手工初始化与排障，见 [backend/README.md](backend/README.md)。
页面会先跳登录页，用 `2024010101` / `cou9001` / `admin0`（无业务授权）或 `admin`（持临时授权），密码统一 `Passw0rd!`
（完整清单见 [backend/README.md](backend/README.md)）。

命令参数、配置项与排错按职责分别写在两个目录的 README 里，本文不重复。

## 六、当前进度

| 能力 | 状态 |
|---|---|
| 六大板块的包结构、DTO / VO / Mapper / Entity | 已就位 |
| 板块一（基本信息）后端 | **已完成**：字段定义驱动、字段级权限与脱敏、待确认区写入/确认/驳回、提交/撤回、变更与审计双日志、乐观锁（全量 290 条单测通过） |
| 公共审核模块（六板块共用） | **已完成**：待审列表、审核通过、审核退回、按班级判定审核权 |
| 登录与鉴权后端 | **已完成**：账号密码登录换 JWT、令牌校验过滤器、登出吊销名单、`sys_user` 与种子账号 |
| 板块二至六的业务逻辑 | 学业、兴趣已实现；**板块四（生活心理）、板块五（职业规划）已完成**：与学业/兴趣共用表单服务（字段定义驱动、可见与可编辑判定、保存/提交/撤回、退回理由回填），另补生活心理的关注标记派生与压力来源条数、职业规划的发展意向字典兜底与毕业学年判定；**板块六（导师寄语）已完成**：独立子表时间线（追加 / 反馈一次）、按角色裁剪内部备注、完成度扩展点，与其余板块共用状态机与双日志 |
| 统一响应体、业务码、全局异常、traceId | 已完成 |
| 接口契约 `openapi.yaml` | 已完成，含 `/auth/*` 与全局 `security`，与后端代码交叉校验一致 |
| 前端六板块页面、路由、请求封装 | **已完成**：表单按后端 `fieldMeta` 渲染，支持保存 / 提交 / 撤回与待确认提示 |
| 辅导员端按学生查看板块 | **已完成**：教师/管理员进板块页先选学生（`GET /students/options`，服务端只返回带班学生），未选择时不发任何板块请求；切换学生时先清空再按请求序号丢弃过期响应，避免「页头 A、内容 B」的串档；提交/撤回只对学生本人出现 |
| 前端审核工作台 | **已完成**：待审列表（状态页签 + 板块 + 学年筛选）、审核详情、通过 / 退回、敏感字段明文、待确认值处理 |
| 前端登录与路由守卫 | **已完成**：登录页、令牌存储、未登录跳登录、角色不足跳 403、401 统一拦截 |
| 前端 mock | 已完成，96 项断言通过（含鉴权、批量建档、批量归档、完成标记、看板与权限配置） |
| 数据库建表脚本 | **已由 Flyway 纳管**：`V1__baseline`（脚本 01→29 全量）、`V2__stage_c_schema`（补 7 张表 + 学业三入口字段）、`V3__auth_session`（登录会话补 5 列），合计 31 张业务表；`db/sql/` 原脚本保留供手工初始化与排障 |
| 档案导出（PDF / Excel） | **已完成**：单人 PDF 与班级汇总 Excel 分列见下方两行 |
| 批量建档 | **已完成**：按学年 + 班级为在读学生生成六板块 DRAFT 实例，已存在逐块跳过（幂等） |
| 前端批量建档页 | **已完成**：本班建档进度、按班级生成、结果汇总（辅导员可见） |
| 批量归档 | **已完成**：毕业名单整批校验六板块，全通过才转 LOCKED，任一未完成整批拒绝并返回未完成清单 |
| 前端毕业归档页 | **已完成**：本班归档名单、六板块完成情况、批量归档确认与结果清单（辅导员可见） |
| 板块完成标记 | **已完成**：判定收口到 `CompletionService`，每次状态流转后同事务重算；定时任务补偿绕过状态机的旁路数据，管理端可手动重算 |
| 前端完成标记展示 | **已完成**：审核详情页展示六板块完成情况与待完成清单 |
| 首页进度聚合 | **已完成**：一次请求返回学生数、六板块完成数、待审量、六板块状态分布与班级完成率，按角色收口数据范围 |
| 前端总览看板 | **已完成**：KPI、六板块堆叠条、班级完成率（辅导员与持授权管理员可见） |
| 字段编辑权限配置（管理员模式） | **已完成**：六个板块共 51 个字段，按板块配置「仅学生 / 仅老师 / 师生均可 / 均不可」；保存写 `arc_field_def.editable_roles` 后即时生效，学生与辅导员的详情 `editable` 位、保存越权校验（`EC-40301`）同步变化；系统推导、系统生成与学号固定只读；保存与恢复默认均写 `PERMISSION_CONFIG` 审计 |
| 管理员内容写保护 | **已完成**：管理员调用板块保存/提交返回 `EC-40303`，板块页强制只读并提示「只配置权限，不改内容」 |
| 前端权限配置页 | **已完成**：六板块页签、逐字段四选一、待保存/已调整/固定只读状态、按角色统计、恢复默认、未保存提示；仅管理员菜单可见，非管理员路由拦截 |
| 管理员菜单收敛 | **已完成**：菜单按「角色 + 临时授权」计算，无授权管理员只保留「字段权限配置、组织架构、账号管理」三项系统管理，路由守卫同步拦截手输 URL（看板/板块/审核统一送到权限页）；板块页只读提示条深链到 `?section=<code>`，并另给 `?section=all` 的 51 字段只读总览 |
| 权限点与组织账号（阶段 A） | **已完成**：36 条权限点（`sys_permission` / `sys_role_permission`）与 `@RequirePermission` 拦截器；学院/专业/班级维护与辅导员绑定；账号开通、停用、重置密码、角色分配、按班批量开通（初始密码身份证后六位） |
| 字段定义配置（阶段 A） | **已完成**：字段新增/修改、必填开关、类型/校验器/选项、可见与可编辑角色、敏感级别、排序与启停；保存后下一次表单请求即生效，系统字段与已有数据字段有保护 |
| 学生批量导入（阶段 A） | **已完成**：xlsx 模板下载、表头/逐行校验、前 20 行预览、部分成功入库（学生主档 + 账号 + 六板块空档案）、错误回执下载、导入任务记录；辅导员限本班，管理员可全部班级 |
| 学业成果与认定（阶段 A） | **已完成**：`arc_rank` 成绩轨迹（只读，教务导入覆盖）、`arc_certificate` 证书、`arc_event` 竞赛科研；学生维护本人证书/竞赛，COU 认定通过/退回（退回必填意见）；学业板块页新增成果面板与成绩/证书导入入口 |
| 单人档案 PDF 导出（阶段 A） | **已完成**：导出任务、六板块字段与已认定成果渲染、五项水印（姓名/学号/导出人/时间/仅供内部使用）、24 小时下载有效期、下载审计；学生需六板块全部通过，COU 可直接导出 |
| 审计与登录日志（阶段 A） | **已完成**：审计日志查询（类型/动作/学生/时间/操作人，管理员全部、师生仅本人）、登录成功/失败日志、越权尝试 `SECURITY/DENY` 审计；管理端新增审计日志页 |
| 敏感字段加密（阶段 A） | **已完成**：`stu_student.id_card` 明文迁移为空，密文 AES-256-GCM + SHA-256 哈希（唯一键）；`arc_profile_item` 的 `basic.idCard` 同步密文；读取时解密后按原口径掩码/查看明文留痕；启动时幂等迁移存量 |
| 临时授权（阶段 B） | **已完成**：管理员申请 1–4 小时只读授权，另一管理员审批；审批通过后旧 JWT 立即生效，到期/撤销立即失效；申请、审批、拒绝、撤销、到期全量审计 |
| 变更记录与申诉（阶段 B） | **已完成**：按学生/板块/类型/时间查询 `arc_change_log`（学生本人、COU 本班、管理员）；学生对变更发起申诉，COU 本班处理；申诉复用 `sys_approval` 并写审计 |
| 班级汇总 Excel（阶段 B） | **已完成**：COU 导出本班按列汇总；手机号/身份证号属敏感列，需管理员审批（4 小时有效），否则 `EC-40304`；导出任务 24 小时下载、水印脚注与审计 |
| 数据字典（阶段 B） | **已完成**：`sys_dict`/`sys_dict_item` 维护兴趣爱好等选项；停用项不删除，字段 `options_json` 同步 `disabled`，新填报拒绝、历史值显示「摄影（已停用）」；管理端 `/admin/dicts` |
| 站内通知与自动保存（阶段 B） | **已完成**：`sys_notification` 覆盖提交待审/审核通过/退回/申诉结果；顶部铃铛未读数、已读/全部已读；六个板块页 35 秒无操作自动保存草稿 |
| 归档解冻与导师更正（阶段 B） | **已完成**：COU 申请、ADMIN 审批解冻，六板块 LOCKED→APPROVED 并留痕/通知；MENTOR 归档后只追加更正记录（`corrects_note_id`/`correction_reason`），不覆盖原文 |
| 附件/文件服务（阶段 B） | **已完成**：`sys_file` 元数据 + 本地私有存储，10MB/图片/PDF 限制、随机文件名、SHA-256、上传/下载审计；`basic.photo` 支持上传、预览与辅导员确认 |
| 上线工程（阶段 C） | **部分完成**：Flyway V1–V3（全新库/存量库均验证，31 张业务表、主表 51 字段）、五容器 compose 5/5 healthy + Nginx、GitHub Actions CI 四个 job（backend / frontend / compose-config / api-drift）、权限矩阵 13/13、安全冒烟 6/6、200 并发 10 分钟压测（2,897 QPS、p95 127.8ms）、数据一致性 0 异常；完整安全扫描、MinIO 备份恢复演练与三方 UAT 签字未完成 |

## 七、协作约定

- **分支**：`feature/*` 开发，经 PR 合入 `main`，两人不直推 `main`；`main` 保持可发布。
- **契约变更**：改 `openapi.yaml` 单独提交并在 PR 说明，前端 mock 与后端 DTO 同步改，不允许「先改代码后补契约」。
- **接口对齐检查**：CI 的 `API drift` 作业用 `scripts/check-api-drift.py` 比对「前端 `src/api` 调用 → 后端映射 → `openapi.yaml` 声明 → jar 内 Controller」四者；新增或改路径必须同步，任一没对齐 PR 直接红（这类不一致在运行时会表现成 404，若被兜底就成了「系统繁忙」）。
- **提交信息**：`feat|fix|docs|chore(范围): 说明`，正文写清做了什么、怎么验证。
- **一个功能一个 PR**：同一功能的前后端改动放同一个 PR，方便对照契约检查。
- **技术约定**（模块边界、字段校验、错误码、状态机、SQL、脱敏、数据库脚本）见 [backend/README.md](backend/README.md)。
- **前端约定**（字段渲染方式、契约同步、提交前检查）见 [frontend/README.md](frontend/README.md)。

## 八、开源协议

仓库尚未添加 `LICENSE`，暂按内部项目处理：项目资料密级为「内部 · 限项目组与学院管理人员」，代码与文档未经学院书面同意不得对外分发或用于其他项目。如需开源，须先经学院确认协议类型并补入 `LICENSE`，同时清理真实学生数据与校内账号信息。
