# 学生成长档案平台 · 项目级开发指南

本指南适用于整个仓库。平台按基本信息、学业发展、兴趣特长、生活心理、职业规划、导师寄语六个板块组织档案，每个板块独立填写、提交和审核；此外还有审核、归档、权限、组织账号、导入导出、审计通知等平台能力。

## 开工前定位

| 任务 | 从哪里开始 |
| --- | --- |
| 确认一期范围、进度、协作方式 | [项目 README](README.md) |
| 调整接口路径、请求字段、响应或错误码 | [共享接口契约](openapi.yaml) |
| 修改业务、校验、数据访问 | [后端 README](backend/README.md)，再查 backend/src/main/java/com/college/growth 下对应模块 |
| 修改页面、请求封装或模拟数据 | [前端 README](frontend/README.md)，再查 frontend/src 下的 views、api 或 mocks |

当前为**功能完成、待 UAT** 阶段：六大板块、审核闭环、权限与组织账号、导入导出、审计通知均已落地，Flyway V1–V12、五容器 compose 与 CI 已就位。开发默认直连真实后端（`VITE_USE_MOCK=false`）；mock 仅用于脱离后端调样式，且只覆盖登录、板块、审核、建档归档、完成度、看板、权限与通知，新模块没有 mock。验收时分别说明验证的是模拟流程还是真实接口。

## 跨端修改

1. 先查 openapi.yaml。接口有变化时先改契约，单独提交契约变更，并在同一功能 PR 中同步两端实现。
2. 后端同步受影响的 DTO、VO 和接口。沿用 Result 响应包装，从 ResultCode 取业务码，保留 traceId 与字段错误 details。
3. 前端同步请求类型与 mocks 下的数据和处理器。字段清单由后端 `fieldMeta` 下发，不要在页面里写死；公共表单复用 SectionShell，板块特有交互放入对应视图。
4. 页面通过 api 层调用接口。开发代理保留 /api 前缀；需要 mock 时在 frontend/.env.local 写 `VITE_USE_MOCK=true` 并重启 Vite。

## 后端业务约束

- 跨模块通过 Service 接口调用。单表操作沿用 MyBatis-Plus，复杂查询写 Mapper XML。
- 实现配置驱动校验时按 arc_field_def.validator 标识匹配规则。状态流转沿用现有五状态模型，状态更新和变更日志在同一事务中提交。
- 身份证、手机号、压力自评和重大事件按敏感级别在接口层剔除或脱敏，日志禁止记录明文。
- SIS 字段物化：导入与建档创建档案后，按 `arc_field_def.source = 'SIS'` 把学籍主数据写入 `arc_profile_item`（只补空缺、不覆盖、身份证 `enc:v1:`、派生字段不落库），随后刷新完成度，变更日志同事务批量写入。存量空白档案不会被自动补齐，用 `deploy/backfill-basic-fields.sh` 或 `POST /api/admin/maintenance/profile-materialize/backfill`（仅系统管理位、幂等、跳过归档、逐档案独立事务）回填；脚本 `BASE_URL` 默认 `http://127.0.0.1:8080/api`，需带 `/api`。
- 学生导入模板按 `UserContext` 动态生成，可导入班级 ⊆ 可查看班级：`ADMIN` 含全部启用班级，辅导员仅本人绑定且启用的班级（持系统管理位 `sys_admin` 同样受限，该系统位不扩大业务数据范围）；其他角色不可导入。班级编码用隐藏 sheet「班级清单」+ 命名区域 `IMPORT_CLASS_CODES` 挂 `G2:G2001` 下拉，无班级时不装下拉并在「填写说明」提示。下拉只是输入引导，预览/执行仍校验班级存在、启用以及在可导入范围内。预览返回 `allClasses/scopeDescription/classSummary` 与全量 `errors`（上限 200），导入任务记 `class_codes`。
- 数据库迁移放入 backend/src/main/resources/db/migration，沿用连续编号的 V{n}__{描述}.sql。已执行脚本的修正通过新迁移交付（当前已到 V12，下一个是 V13）。

## 本地运行与验证

后端使用 JDK 17、Maven 3.9+，前端使用 Node.js 18+、npm 9+。下列命令均从仓库根目录执行。

| 目的 | 命令 |
| --- | --- |
| 安装前端锁定依赖 | `npm --prefix frontend ci` |
| 启动前端（默认直连真实后端） | `npm --prefix frontend run dev` |
| 启动本地 MySQL、Redis 与 MinIO | `docker compose up -d mysql redis minio` |
| 启动后端 | `mvn -f backend/pom.xml spring-boot:run` |
| 验证后端修改 | `mvn -f backend/pom.xml test` |
| 存量档案回填（需管理员账号） | `ADMIN_USER=admin ADMIN_PASSWORD='***' ./deploy/backfill-basic-fields.sh` |
| 检查前端类型 | `npm --prefix frontend run type-check` |
| 验证 mock 或接口类型变更 | `npm --prefix frontend run smoke:mock` |
| 验证菜单口径 | `npm --prefix frontend run check:nav` |
| 验证前端构建（含类型检查） | `npm --prefix frontend run build` |

页面入口为 http://localhost:5173，后端健康检查为 http://localhost:8080/api/actuator/health。开发时只起依赖容器，不要 `docker compose up -d` 全栈，否则后端容器会占用 8080。

## 文档约定

- 根目录只放跨端共享物与两端 README；不新建游离的 `docs/` 目录，阶段性计划、UAT 记录、排障说明写进对应端的 README 或 PR 描述。
- 改目录结构、启动方式、端口、环境变量或模块能力时，同步更新根 README 与受影响端的 README，避免文档与代码脱节。

交付时记录实际执行的检查及结果，说明仍未验证的业务路径。仓库按内部项目管理，对外分发须经学院书面同意。
