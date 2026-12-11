# 学生成长档案平台 · 后端

> Spring Boot 3.2 单体服务，按六大档案板块与平台能力分包，提供统一的响应结构、业务码与链路追踪。

本目录（`backend/`）是后端工程根，`pom.xml`、`src/` 都在这层，**Maven 命令均在本目录下执行**。项目总览见[根 README](../README.md)，接口契约见 [openapi.yaml](../openapi.yaml)，前端说明见 [frontend/README.md](../frontend/README.md)。

## 一、职责与边界

后端负责：

- **业务规则**：板块状态流转、字段可编辑判定、完成度计算，前端只做展示，不复制规则。
- **字段定义下发**：按字段定义表（`arc_field_def`）返回板块字段与权限位，前端据此渲染表单。
- **校验**：接口层用 Bean Validation 兜底，业务层按字段定义校验，错误按字段返回明细。
- **持久化**：MySQL 存业务数据，MyBatis-Plus 做单表访问，复杂查询走 XML。
- **统一出入口**：所有响应经 `Result` 包装，所有异常经 `GlobalExceptionHandler` 转换，每个请求带 `traceId`。
- **安全边界**：高敏字段（身份证、手机、心理与资助信息）在接口层剔除或脱敏，不依赖前端隐藏。
- **认证与授权**：账号密码登录换 JWT，令牌校验统一在 `JwtAuthFilter` 完成；授权在 Service 层按 `UserContext` 判定。

后端**不负责**：页面渲染、表单交互、前端路由。前后端只通过 `openapi.yaml` 约定的 HTTP 接口耦合。

## 二、技术栈与规模

| 项 | 选型 | 版本 |
|---|---|---|
| 语言 | Java | 17 |
| 框架 | Spring Boot（Web / Validation / Actuator / Data Redis） | 3.2.12 |
| 持久层 | MyBatis-Plus（`mybatis-plus-spring-boot3-starter`） | 3.5.7 |
| 迁移 | Flyway（`flyway-core` + `flyway-mysql`） | 随 Boot 管理 |
| 驱动 | MySQL Connector/J | 随 Boot 管理 |
| 数据库 | MySQL，字符集 `utf8mb4`，排序 `utf8mb4_0900_ai_ci` | 8.0.32+ |
| 缓存 | Redis（令牌吊销名单） | 7.x |
| 导出 | Apache POI（Excel） | 随 Boot 管理 |
| 构建 | Maven，单模块 | 3.9+ |
| 辅助 | Lombok、spring-boot-starter-test | — |

产物：`target/student-growth-platform.jar`。代码规模：366 个主代码类（含 32 个 Controller）、50 个测试类（323 条用例，2 条跳过）。

## 三、目录结构

```
backend/
├── pom.xml                                      # 构建：Spring Boot 3.2.12，单模块
├── Dockerfile                                   # Maven 构建 + JRE 运行，暴露 8080
├── src/
│   ├── main/
│   │   ├── java/com/college/growth/
│   │   │   ├── GrowthPlatformApplication.java   # 启动入口
│   │   │   ├── auth/                            # 登录、JWT、改密、吊销名单
│   │   │   ├── common/                          # 平台公共层（各业务模块复用）
│   │   │   │   ├── constant/                    # 通用常量
│   │   │   │   ├── context/                     # CurrentUser、UserContext
│   │   │   │   ├── dto/                         # 跨模块 DTO
│   │   │   │   ├── enums/                       # 板块、状态、角色枚举
│   │   │   │   ├── exception/                   # BusinessException、全局异常处理
│   │   │   │   ├── field/                       # 字段定义、校验器注册表、脱敏规则
│   │   │   │   ├── log/                         # 变更日志与审计日志
│   │   │   │   ├── org/                         # 班级归属与审核权解析
│   │   │   │   ├── profile/                     # 板块实例/字段值、值编解码、待确认区
│   │   │   │   ├── result/                      # Result、ResultCode、分页
│   │   │   │   ├── security/                    # 身份证加解密与存量迁移、密码哈希
│   │   │   │   ├── student/                     # 学生主数据与 SIS 字段同步
│   │   │   │   ├── util/                        # 文本规范化学年计算等纯函数
│   │   │   │   └── web/                         # TraceIdFilter、JwtAuthFilter、权限拦截
│   │   │   ├── config/                          # Jackson / MyBatis-Plus / 定时任务配置
│   │   │   │   └── field/                       # 字段定义管理（管理员）
│   │   │   ├── basic/ academic/ interest/       # 板块一至三
│   │   │   ├── life/ career/ mentor/            # 板块四至六
│   │   │   ├── academic/record/                 # 成绩轨迹、证书、竞赛科研与导入
│   │   │   ├── review/                          # 公共审核：状态机、待审列表、审核结论
│   │   │   ├── completion/                      # 完成标记：判定、重算、定时补偿
│   │   │   ├── dashboard/                       # 首页进度聚合
│   │   │   ├── ai/                              # AI 生成：学生简历与现状总结（可选，默认关闭）
│   │   │   ├── enroll/                          # 批量建档
│   │   │   ├── archive/                         # 批量归档与解冻审批
│   │   │   ├── permission/                      # 字段权限矩阵与权限点
│   │   │   ├── org/                             # 学院/专业/班级
│   │   │   ├── account/                         # 账号生命周期
│   │   │   ├── student/                         # 学生下拉
│   │   │   ├── importer/                        # 学生 xlsx 导入
│   │   │   ├── export/                          # 单人档案 Excel 与班级 Excel
│   │   │   ├── file/                            # 附件元数据与本地私有存储
│   │   │   ├── change/                          # 变更记录与申诉
│   │   │   ├── audit/                           # 审计日志与登录日志
│   │   │   ├── dict/                            # 数据字典
│   │   │   ├── notification/                    # 站内通知
│   │   │   ├── grant/                           # 临时授权
│   │   │   └── ledger/                          # 班级台账
│   │   └── resources/
│   │       ├── application.yml                  # 端口、数据源、Redis、JWT、Flyway、导出
│   │       ├── db/migration/                    # Flyway V1–V12
│   │       ├── db/sql/                          # 原始建表与种子脚本 01 → 32（手工初始化用）
│   │       └── mapper/
│   │           ├── dashboard/                   # 看板聚合 SQL
│   │           ├── ledger/                      # 台账分页 SQL
│   │           └── review/                      # 待审列表 SQL
│   └── test/java/com/college/growth/            # 50 个测试类，覆盖板块、审核、权限、导入导出等
└── README.md
```

六个板块的包结构完全同构，每板块 11 个类：

| 子包 | 类 | 职责 |
|---|---|---|
| `common/` | `<Name>Constants` | 板块编码、字段前缀、接口路径、物理表名 |
| `config/` | `<Name>ModuleConfig` | 板块专属装配点（当前为空壳） |
| `controller/` | `<Name>SectionController` | 路由与参数入口，只做转发 |
| `dto/` | `<Name>SectionSaveDTO` | 保存入参 + 接口层校验注解 |
| `entity/` | `<Name>Profile` | 板块实例，对应 `arc_profile` |
| `exception/` | `<Name>SectionException` | 板块业务异常 |
| `mapper/` | `<Name>ProfileMapper` | MyBatis-Plus 数据访问 |
| `service/` | `<Name>SectionService` | 板块对外唯一入口 |
| `service/impl/` | `<Name>SectionServiceImpl` | 板块业务实现 |
| `util/` | `<Name>SectionUtils` | 板块内纯函数 |
| `vo/` | `<Name>SectionVO` | 板块详情视图 |

新增板块照抄这套结构即可，不引入第二套命名。

## 四、分层与调用链

```
HTTP 请求
  → TraceIdFilter（生成 traceId 写入 MDC 与响应头 X-Trace-Id）
  → JwtAuthFilter（校验 Authorization: Bearer，解析身份写入 UserContext；失败即 401）
  → Controller（@Valid 校验入参，DTO 收参，返回 Result<VO>）
  → Service（业务规则、状态流转、事务边界）
  → Mapper（MyBatis-Plus 单表操作，复杂查询走 XML）
  → MySQL
异常统一抛 BusinessException → GlobalExceptionHandler → Result + 对应 HTTP 状态码
```

职责边界：

- **Controller 不写业务**，不直接调 Mapper，只做参数绑定与结果包装。
- **Service 不碰 HTTP**，不感知 `Result`，返回领域对象或 VO。
- **DTO / VO / Entity 三者不混用**：DTO 只进不出，VO 只出不进，Entity 不外泄到接口层。
- **跨模块只经 Service 接口调用**，禁止跨模块直连他表。

平台公共层已具备的能力：

| 组件 | 作用 |
|---|---|
| `Result<T>` | 固定结构 `code / message / traceId / timestamp / data / details`，`data` 与 `details` 按 `non_null` 序列化 |
| `ResultCode` | 业务码枚举，含 HTTP 状态与默认文案，共 31 个码值 |
| `BusinessException` | 业务异常，携带 `ResultCode` 与自定义文案 |
| `GlobalExceptionHandler` | 参数类 400、未登录 401、字段校验 422、状态冲突 409、未捕获异常 500，字段校验附 `details` |
| `TraceIdFilter` | 每请求生成 32 位 traceId，写入 MDC 与 `X-Trace-Id` 响应头 |
| `JwtAuthFilter` | 校验 Bearer 令牌并把身份注入 `UserContext`，白名单仅 `/auth/login`、`/actuator`、`/error` |
| `@RequirePermission` | 按 `sys_permission` 权限点拦截（`permission/support`），35 条权限点按角色授权 |
| `IdCardCrypto` | 身份证 AES-256-GCM 加密 + SHA-256 哈希，密钥取 `ID_CARD_KEY`，启动时幂等迁移存量 |
| `MybatisPlusConfig` | 分页插件 + `BlockAttackInnerInterceptor`，阻断全表 update / delete |
| `JacksonConfig` | 固定东八区，日期按字符串输出，时间为带偏移的 ISO-8601 |

## 五、六大板块

板块编码同时用作 `arc_profile.section_code`、字段编码前缀与接口路径段，全平台只有一套叫法。

| # | 板块 | 编码 | 包路径 | 字段前缀 | 涉及物理表 |
|---|---|---|---|---|---|
| 一 | 基本信息 | `BASIC` | `com.college.growth.basic` | `basic.` | `arc_profile`、`arc_profile_item`、`arc_field_def` |
| 二 | 学业发展 | `ACADEMIC` | `com.college.growth.academic` | `academic.` | `arc_profile`、`arc_rank`、`arc_certificate`、`arc_event` |
| 三 | 兴趣特长 | `INTEREST` | `com.college.growth.interest` | `interest.` | `arc_profile` |
| 四 | 生活心理 | `LIFE` | `com.college.growth.life` | `life.` | `arc_profile` |
| 五 | 职业规划 | `CAREER` | `com.college.growth.career` | `career.` | `arc_profile` |
| 六 | 导师寄语 | `MENTOR` | `com.college.growth.mentor` | `mentor.` | `arc_mentor_note` |

六个板块共用 `arc_profile` 一张表，所有查询必须显式带 `section_code` 条件。板块状态固定五个，不得新增：

```
DRAFT（草稿） → SUBMITTED（已提交） → APPROVED（已通过） → LOCKED（已归档）
                     ↓
                 RETURNED（已退回） → 可再次提交
```

仅 `DRAFT` / `RETURNED` 允许保存与提交。状态流转只能调用公共审核模块（`com.college.growth.review`），板块实现不得直接改 `arc_profile.status`。

字段的类型、校验、必填、权限全部读定义表，代码里不再维护第二份字段清单。六板块共 51 个字段（16 / 8 / 4 / 12 / 5 / 6），新增一个字段＝加一条 `arc_field_def`，不需要改 Service、DTO 或接口契约。

| 表 | 作用 |
|---|---|
| `arc_field_def` | 字段定义：类型、必填、来源、可见/可编辑角色、校验标识、枚举、排序 |
| `arc_profile_item` | 字段值，一行一个字段；`pending_*` 为待辅导员确认区 |
| `arc_change_log` | 字段修改与状态流转留痕，与业务同事务 |
| `sys_audit_log` | 审计日志：提交、撤回、审核、查看明文、处理待确认值，不存业务明文 |

## 六、模块与接口

接口统一以 `/api` 为前缀（`server.servlet.context-path`）。下表给出每个模块的代表性路径，请求体、响应体与错误码的完整定义以 [openapi.yaml](../openapi.yaml)（110 条路径）为准。

### 6.1 板块通用接口

`{code}` 取 `basic` / `academic` / `interest` / `life` / `career` / `mentor`：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/sections/{code}/{studentId}?academicYear=` | 板块详情（含 `fieldMeta` 字段权限位） |
| PUT | `/sections/{code}/{studentId}` | 保存草稿，逐字段校验后写入 |
| POST | `/sections/{code}/{studentId}/submit?academicYear=` | 提交，校验必填后交状态机转 `SUBMITTED` |
| POST | `/sections/{code}/{studentId}/withdraw?academicYear=` | 撤回（仅学生本人，限一次） |

基本信息额外提供待确认区与学籍同步：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/sections/basic/{studentId}/fields/{fieldCode}/reveal` | 查看敏感字段明文（COU / 持授权管理员，写审计） |
| POST | `/sections/basic/{studentId}/fields/{fieldCode}/confirm` | 确认待确认值（本班辅导员） |
| POST | `/sections/basic/{studentId}/fields/{fieldCode}/reject` | 驳回待确认值（本班辅导员） |
| POST | `/sections/basic/{studentId}/sync-student` | 用 `stu_student` 强制覆盖 SIS 字段（本班辅导员 / 持授权管理员） |

导师寄语使用独立时间线：

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/sections/mentor/{studentId}/notes` | 追加谈话记录（辅导员，内部备注按角色裁剪） |
| POST | `/sections/mentor/{studentId}/notes/{noteId}/feedback` | 学生反馈一次即锁定 |
| POST | `/sections/mentor/{studentId}/corrections` | 归档后更正（不覆盖原文，仅追加） |

### 6.2 审核、建档、归档与统计

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/review/tasks?sectionCode=&status=&classId=&academicYear=&pageNum=&pageSize=` | 待审列表，辅导员只看本班 |
| POST | `/review/{code}/{studentId}/approve` | 审核通过，`SUBMITTED → APPROVED` |
| POST | `/review/{code}/{studentId}/reject` | 审核退回，理由 ≥10 字，`SUBMITTED → RETURNED` |
| GET | `/profiles/classes?academicYear=` | 本班建档进度 |
| POST | `/profiles/batch-create` | 按学年 + 班级批量生成六板块空实例，已存在跳过 |
| GET | `/archive/candidates?academicYear=&classCode=` | 归档名单与六板块完成情况 |
| POST | `/archive/batch` | 批量归档，全部通过才转 `LOCKED`，任一未完成整批拒绝 |
| POST | `/archive/unfreeze` | COU 申请解冻 |
| GET | `/archive/unfreeze` | 解冻申请列表 |
| POST | `/archive/unfreeze/{id}/approve` \| `/reject` | 管理员审批解冻 |
| GET | `/completion/students/{studentId}?academicYear=` | 六板块完成标记（缺块为「未建档」） |
| POST | `/completion/refresh?studentId=&academicYear=` | 手动重算；省略 `studentId` 即整学年（仅持授权管理员） |
| GET | `/dashboard/overview?academicYear=&classCode=` | 首页进度聚合 |
| GET | `/ai/resume?academicYear=` | 学生本人简历（AI，仅 STU；未启用返回 `EC-50301`） |
| GET | `/ai/resume/docx?academicYear=` | 学生本人简历 Word 下载（复用生成与缓存） |
| GET | `/ai/summary?academicYear=&classCode=` | 学院/班级现状总结（AI；COU/VIEWER/持授权 ADMIN） |
| GET | `/students/options?classCode=&keyword=` | 数据范围内可选学生 |
| GET | `/ledger/classes` | 台账班级列表与进度 |
| GET | `/ledger/tasks` | 台账待办分页 |

### 6.3 字段、权限、组织与账号

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/permissions` | 六板块字段权限矩阵 |
| PUT | `/admin/permissions/{sectionCode}` | 按板块整批保存可编辑角色 |
| POST | `/admin/permissions/{sectionCode}/reset` | 恢复默认 |
| GET | `/admin/fields` \| `/admin/fields/meta` | 字段定义列表与元数据 |
| POST | `/admin/fields` | 新增字段 |
| PUT | `/admin/fields/{id}` \| `/{id}/status` \| `/{id}/required` | 修改字段、启停、必填开关 |
| GET | `/permissions/me` \| `/permissions/catalog` | 当前用户权限点与权限点字典 |
| GET | `/org/options` | 组织下拉（学院/专业/班级） |
| GET/POST/PUT | `/org/colleges`、`/org/majors`、`/org/classes` | 组织维护 |
| PUT | `/org/classes/{id}/counselor` \| `/{id}/status` | 辅导员绑定、班级启停 |
| GET/POST | `/account/users` | 账号列表与开通 |
| PUT | `/account/users/{id}/status` \| `/{id}/role` | 停用/启用、角色分配 |
| POST | `/account/users/{id}/reset-password` | 重置密码 |
| POST | `/account/batch-open` | 按班批量开通（初始密码身份证后六位） |
| PUT | `/account/users/{id}/sys-admin` | 授予/收回系统管理位（仅最高权限，`EC-40304`） |
| PUT | `/account/super-admin/transfer` | 转交最高权限（仅最高权限，双方令牌失效） |

### 6.4 导入、导出与文件

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/import/students/template` | 学生导入模板（按当前账号可导入班级生成，「班级编码」列为下拉选择） |
| POST | `/admin/import/students/preview` \| `/execute` | 预览（导入范围、各班行数、全部非法行；样本前 20 行）、部分成功入库，任务记录 class_codes |
| GET | `/admin/import/tasks` \| `/tasks/{id}/receipt` | 导入任务与错误回执 |
| GET | `/academic/records/import/ranks/template` 等 | 成绩/证书导入模板、预览、执行、回执 |
| GET/POST/PUT/DELETE | `/academic/records/{studentId}`、`/certificates`、`/events` | 学业成果维护与认定 |
| POST | `/export/profiles/{studentId}` | 创建单人档案 Excel 导出任务 |
| GET | `/export/tasks/{id}` \| `/tasks/{id}/download` | 任务状态与 24 小时下载 |
| POST | `/export/class` | 班级汇总 Excel（敏感列页面二次确认） |
| GET | `/files/{id}` \| `/files/{id}/download` | 附件查看与下载 |
| POST | `/admin/maintenance/profile-materialize/backfill` | 存量档案补齐 SIS 字段（系统管理员，幂等） |

**SIS 字段物化**：学生导入（`/admin/import/students/execute`）与批量建档（`/profiles/batch-create`）在创建六板块空档案后，会按 `arc_field_def` 中 `source = 'SIS'` 且配置了 `source_field` 的字段，把学籍主数据写入 `arc_profile_item`，只补空缺、不覆盖既有值、不触发必填校验，随后刷新该板块完成度。身份证字段（`basic.idCard`）专用加密存储（`enc:v1:` 前缀，由 `FieldValueCodec` 按字段编码特判，与 `sensitive_level` 无关），派生字段（如专业）不落库、由班级回查。因此导入/建档后基本信息页可直接看到姓名、学号、性别、民族、籍贯、班级等字段，学生只需补自填项（如紧急联系电话）即可完成填报。物化只作用于本次新建的档案；上线前已存在的空档案不会自愈，需由系统管理员调用 `POST /admin/maintenance/profile-materialize/backfill`（或 `deploy/backfill-basic-fields.sh`）一次性补齐——幂等、只补空缺、跳过已归档档案。

### 6.5 留痕与运营

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/changes` | 变更记录查询（学生本人 / 本班 / 全部） |
| POST | `/changes/{changeId}/appeals` | 学生对变更发起申诉 |
| GET | `/changes/appeals` | 申诉列表 |
| POST | `/changes/appeals/{id}/approve` \| `/reject` | 辅导员处理申诉 |
| GET | `/audit/logs` \| `/audit/login-logs` | 审计日志、登录日志 |
| GET | `/dict/{code}` | 业务字典（如兴趣爱好选项） |
| GET/POST/PUT | `/admin/dicts`、`/admin/dicts/{code}/items` | 字典维护，停用项保留历史展示 |
| GET | `/notifications/unread-count` | 未读数 |
| POST | `/notifications/{id}/read` \| `/notifications/read-all` | 已读 |
| POST/GET | `/admin/temp-grants/applications`、`/active` | 临时授权申请与查询 |
| POST | `/admin/temp-grants/applications/{id}/approve` \| `/reject` \| `/revoke` | 审批与撤销 |

### 6.6 登录鉴权

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/auth/login` | 账号密码换令牌，**唯一的匿名业务接口** |
| GET | `/auth/me` | 当前登录用户，供前端刷新后恢复登录态 |
| POST | `/auth/password` | 修改密码；首次登录未改密时其他接口返回 `EC-40305` |
| POST | `/auth/logout` | 令牌 `jti` 写入 Redis 吊销名单，立即失效 |

| 类 | 职责 |
|---|---|
| `AuthController` | `/auth/**` 四个接口 |
| `AuthService` | 登录校验（账号不存在也跑一次假哈希，避免时序泄露）、签发令牌、改密、登出 |
| `JwtService` | HS256 签发与解析，载荷 `sub/role/grant/name/jti/iat/exp`；密钥不足 32 字符启动即失败 |
| `PasswordHasher` | PBKDF2WithHmacSHA256，格式 `pbkdf2$迭代$salt$hash`，定长比对 |
| `TokenBlacklistService` | Redis 存被吊销的 `jti`（TTL = 剩余有效期）；Redis 不可用时 fail-open |

当前用户身份**只来自令牌**，`UserContext` 由 `JwtAuthFilter` 填充；请求头 `X-User-Id` / `X-User-Role` / `X-Temp-Grant` 已移除，再发送也不会生效。角色差异仍在业务侧判定：

| 角色 | 数据范围 |
|---|---|
| `STU` | 只能读写本人档案（`studentId` 取自令牌） |
| `COU` | 按 `org_class.counselor_user_id` 判定本班 |
| `ADMIN` | 默认无业务数据权限，`sys_user.temp_grant = 1` 或持有效临时授权才可只读（否则 `EC-40302`） |
| `VIEWER` | 全院只读，写请求一律 `EC-40303` |

角色之上还有两个**可授予的布尔位**，与数据范围正交：

| 位 | 列 | 决定 | 不决定 |
|---|---|---|---|
| 系统管理位 | `sys_user.sys_admin` | 是否出现「系统管理」菜单、能否调用系统管理接口（`CurrentUser.canManageSystem()`） | 任何业务数据范围与字段级权限 |
| 最高权限 | `sys_user.super_admin` | 能否授予/收回系统管理位、转交最高权限（`CurrentUser.canGrantAdmin()`） | 同上 |

- 历史 `ADMIN` 账号在 `V12` 迁移时自动获得系统管理位；最高权限全系统唯一，迁移只把它留给「启用账号里 id 最小的管理员」（通常就是 `admin`），其余管理员的最高权限需要由他转交；
- 两个位不写进 JWT：`JwtAuthFilter` 每请求回表读取，授权/收回/转交同时递增目标账号 `token_version`，旧令牌下一次请求即 `EC-40101`；
- 授权类接口（`PUT /account/users/{id}/sys-admin`、`PUT /account/super-admin/transfer`）只认最高权限，其他人返回 `EC-40304`；
- `PermissionService` 为持位者叠加的只有 `org:*` / `account:*` / `config:*` / `import:*` / `audit:*` / `grant:temp:*` / `archive:profile:unlock` 等系统维护类权限点，业务数据权限不在其中。

演示账号由 `09_insert_user_seed.sql` 写入，密码统一 `Passw0rd!`：

| 登录名 | 角色 | 说明 |
|---|---|---|
| `2024010101` | STU | 李明，关联 `studentId=1001` |
| `2024010102` / `2024010201` / `2024010301` | STU | 王芳 / 陈晨 / 赵敏，分别关联 1002–1004 |
| `2024010103`–`2024010410` | STU | 33 号脚本新增的 36 名学生（1005–1040），密码同上 |
| `cou9001` / `cou9002` / `cou9003` | COU | 辅导员，分别带软件 2401/2402、电子 2401、软件 2403 |
| `admin` | ADMIN | 持临时授权（`temp_grant=1`），可读业务数据；`V12` 后同时持系统管理位与最高权限 |
| `admin0` | ADMIN | 无业务授权，用于验证 `EC-40302`；权限配置不要求临时授权；`V12` 后持系统管理位、不持最高权限 |

令牌默认 8 小时有效，可通过 `JWT_TTL_HOURS` 调整；签名密钥取 `JWT_SECRET`，**生产必须覆盖**，`application.yml` 里的默认值仅供本地联调。密码摘要算法与迭代次数变更后老账号需重置密码（无平滑迁移）。

业务码按类别分段，明细只在契约与 `ResultCode` 里维护，此处不重复：

| 段位 | 含义 | 典型码 |
|---|---|---|
| `EC-400xx` | 参数与请求格式 | `EC-40001` / `EC-40002` / `EC-40003` |
| `EC-401xx` | 登录与令牌 | `EC-40101` / `EC-40102` / `EC-40103` / `EC-40104` / `EC-40105` |
| `EC-403xx` | 权限与数据范围 | `EC-40301` / `EC-40302` / `EC-40303` / `EC-40305` |
| `EC-409xx` | 状态冲突 | `EC-40902` / `EC-40903` / `EC-40907` |
| `EC-410xx` | 导出与文件 | `EC-41001` |
| `EC-422xx` | 字段校验 | `EC-42201` / `EC-42202` / `EC-42203` |
| `EC-500xx` | 服务端异常 | `EC-50000` / `EC-50001` / `EC-50002` / `EC-50003` |

### 6.7 关键设计取舍

- **审核是跨板块能力**：`ProfileWorkflowService` 是唯一状态机（提交、撤回、通过、退回），板块只负责「内容是否齐全」，审核模块负责「谁能改、何时能改、留什么痕」。新增板块调用 `submit(...)` 即可被 `/review/**` 纳管。
- **完成标记只算一次**：`CompletionService` 是唯一判定入口，状态流转、定时补偿、手动重算三条路径共用；标记写在 `arc_profile.completed`，更新用 `lambdaUpdate` 避开乐观锁。
- **归档整批语义**：先全量校验再统一写库，名单里只要一人未完成就谁都不动，未完成清单放在 `Result.data.rejected`。
- **权限只写一列**：字段可编辑角色落在 `arc_field_def.editable_roles`，保存即生效；管理员永远不能写内容（`EC-40303`），固定只读字段不可放开。
- **看板一个端点返回全部数字**：避免前端并发打十几个接口后自行加总，出现「已建档 12 人却完成 15 人」这类自相矛盾。
- **附件落本地私有目录**：随机文件名 + SHA-256，10MB 限制，仅 jpg/png/webp/pdf；MinIO 尚未接入。
- **AI 只做表达层**：数据范围、敏感字段过滤、统计数字都在服务端完成，模型只改写已给定事实；生活心理、导师内部备注与 `sensitive_level > 0` 字段不进入提示词。

## 七、配置要求

配置集中在 `src/main/resources/application.yml`，环境相关项全部通过环境变量注入，**不要把真实口令写进仓库**。

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| `SERVER_PORT` | `8080` | 服务端口，`context-path` 固定为 `/api` |
| `SPRING_PROFILES_ACTIVE` | `dev` | 运行环境标识 |
| `DB_HOST` / `DB_PORT` | `127.0.0.1` / `3306` | MySQL 地址 |
| `DB_NAME` | `student_growth` | 库名 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `root` | 数据库账号，生产必须改 |
| `DB_POOL_SIZE` | `20` | Hikari 最大连接数 |
| `REDIS_HOST` / `REDIS_PORT` | `127.0.0.1` / `6379` | Redis 地址 |
| `REDIS_DATABASE` / `REDIS_PASSWORD` | `0` / 空 | Redis 库号与口令 |
| `FLYWAY_ENABLED` | `true` | 是否在启动时执行迁移 |
| `JWT_SECRET` | 32 位开发用默认值 | 令牌签名密钥，**生产必须覆盖**；少于 32 字符启动失败 |
| `JWT_TTL_HOURS` | `8` | 令牌有效期（小时），同时决定吊销名单的 TTL 上限 |
| `ID_CARD_KEY` | 开发用固定密钥 | 身份证 AES-256-GCM 密钥，base64 编码的 32 字节；**生产必须覆盖**，否则重启后无法解密历史数据 |
| `FILE_DIR` | 空（系统临时目录） | 附件私有存储目录，`growth.file.dir` |
| `EXPORT_DIR` | 空（系统临时目录） | 单人/班级 Excel 导出落盘目录 |
| `LOG_LEVEL_APP` | `info` | 业务包日志级别；排查时用 `debug` 临时打开 |
| `COMPLETION_REFRESH_ENABLED` | `true` | 完成标记定时补偿开关；多实例部署时可只在一台上开启 |
| `COMPLETION_REFRESH_CRON` | `0 30 3 * * ?` | 补偿任务执行时间，Spring 6 段 cron |
| `AI_ENABLED` | `false` | AI 能力总开关；开启还需配置非空 `AI_API_KEY` |
| `AI_BASE_URL` | `https://maas-api.simple-server.cn/v1` | OpenAI 兼容端点，需以版本段结尾 |
| `AI_API_KEY` | 空 | 模型密钥，**只从环境变量注入**，禁止入库、禁止下发前端 |
| `AI_MODEL` | `qwen3.8-flash` | 模型标识，如 `qwen3.8-flash` / `deepseek-v4.1-flash` |
| `AI_DAILY_LIMIT` | `20` | 每账号每日生成次数（简历与总结合并计算） |
| `AI_TIMEOUT_SECONDS` | `30` | 单次模型调用读超时 |

固定项，改动前先确认影响：

- **时区与字符集**：连接串带 `serverTimezone=Asia/Shanghai`、`characterEncoding=utf8`；`server.servlet.encoding` 强制 UTF-8，不得随意调整。
- **Jackson**：`default-property-inclusion: non_null` 决定了 `data` / `details` 为空时不出现在响应里，前端按「字段可能不存在」处理。
- **MyBatis-Plus**：`id-type: assign_id`（雪花 ID）、逻辑删除字段 `deleted`（1 删除 / 0 正常）、下划线转驼峰、`mapper-locations: classpath*:/mapper/**/*.xml`。
- **上传限制**：`spring.servlet.multipart` 单文件 20MB、单请求 100MB；业务层附件另限 10MB 与四种 MIME。
- **Actuator**：只暴露 `health`、`info`，`health` 明细仅在授权时显示。

本地依赖用仓库根目录的 `docker-compose.yml`（MySQL 8.0.32 + Redis 7 + MinIO）。开发时只起依赖，不要 `up` 全栈（后端容器会占用 8080）：

```bash
# 在 backend/ 下
docker compose -f ../docker-compose.yml up -d mysql redis minio
# 或在仓库根目录
docker compose up -d mysql redis minio
```

## 八、数据库初始化

**推荐：交给 Flyway。** 应用启动时 `spring.flyway` 会自动执行 `src/main/resources/db/migration/` 下的迁移，全新库直接建表、存量库以 `baseline-version: 0` 打基线后继续增量：

| 迁移 | 内容 |
|---|---|
| `V1__baseline` | 脚本 01→29 全量拼接（由 `scripts/build-flyway-baseline.ps1` 生成，勿手改） |
| `V2__stage_c_schema` | 脚本 30：补 7 张表（sys_role / sys_user_role / sys_role_data_scope / stu_class_history / stu_counselor_scope / arc_section / sys_config）与学业三入口字段，主表达 51 字段 |
| `V3__auth_session` | 脚本 31：`sys_user` 补首个强制改密、失败锁定、token 版本等 5 列 |
| `V4__clear_stale_pending` | 脚本 32：把「标记为待确认但候选值全空」的残留记录回退为无待确认 |

**手工初始化**（排障或逐条核对时用）：`src/main/resources/db/sql/` 下共 32 个文件，按文件名前缀数字 **01 → 32** 顺序执行；脚本幂等，可重复跑：

| 脚本 | 内容 |
|---|---|
| `01` | 核心表：板块实例、字段定义、字段值、变更日志、班级 |
| `02` | 班级种子 |
| `03` | 板块一 16 个字段定义 |
| `04` | 系统审计日志表 |
| `05` | `arc_field_def` 增加 `source_field` 并回填 7 个 SIS 字段映射 |
| `06` / `07` | 学生主数据表与 4 人种子 |
| `08` / `09` | 账号表与 8 个演示账号 |
| `10` | 学业发展、兴趣特长字段定义（5 + 4） |
| `11` | 字段权限列（`default_editable_roles`） |
| `12` | 板块四至六共 23 个字段定义 |
| `13` | 生活心理字段口径对齐 |
| `14` | 导师谈话记录子表 `arc_mentor_note` |
| `15` | 35 条权限点与角色授权（敏感导出审批已由 `39` 移除） |
| `16` | 组织架构（学院/专业/班级） |
| `17` | 学生导入任务表 |
| `18` / `19` | 学业成果子表与导入权限 |
| `20` | 单人档案导出任务表（现用于 Excel） |
| `21` | 登录日志表 |
| `22` | 身份证加密列 |
| `23` | 临时授权申请/审批 |
| `24` | 变更记录申诉 |
| `25` | 班级 Excel 导出任务（敏感列审批已停用） |
| `26` | 数据字典 |
| `27` | 站内通知 |
| `28` | 归档解冻审批 + 导师更正字段 |
| `29` | 附件元数据 `sys_file` |
| `30` | 阶段 C 补表与学业三入口字段 |
| `31` | 登录会话补列 |
| `32` | 清理残留待确认标记 |
| `33` | 演示数据补齐：4 班 / 40 生 / 3 辅导员（对应 Flyway `V5`） |
| `34` | 查阅员只读角色（`V6`） |
| `35` | 基本信息身份证改为可选（`V7`） |
| `36` | 学生资助填报与六板块原表对齐（`V8`） |
| `37` | 生活心理重大事件改为学生申请（`V9`） |
| `38` | 单人档案导出改 Excel：权限码更名、清理 PDF 水印配置（`V10`） |
| `39` | 移除敏感列导出审批权限点（`V11`） |
| `40` | 系统管理位与最高权限两列 + 历史 ADMIN 升位（`V12`） |
| `41` | 最高权限持有者自救（重置密码/解锁，运维手工执行，不参与 Flyway） |

```bash
# 单条执行（必须带 utf8mb4，否则中文 COMMENT 会失败）
mysql -uroot -proot --default-character-set=utf8mb4 student_growth \
  < src/main/resources/db/sql/01_create_core_tables.sql

# 按顺序全量执行
for f in $(ls src/main/resources/db/sql/*.sql | sort); do
  mysql -uroot -proot --default-character-set=utf8mb4 student_growth < "$f" || break
done

# 自检：六板块应为 16 / 8 / 4 / 12 / 5 / 6，合计 51 个字段；students=4、users=8
mysql -uroot -proot --default-character-set=utf8mb4 student_growth -e \
  "select section_code, count(*) fields from arc_field_def where status=1 group by section_code;
   select count(*) students from stu_student;
   select count(*) users from sys_user;"
```

> **存量库升级**：老库没有 `arc_field_def.source_field` 列，先跑 `05`，再跑 `06`/`07`。`01` 只对全新库生效（`CREATE TABLE IF NOT EXISTS`）。
> 权限配置上线后，`03` / `10` / `12` 重跑只更新字段元数据，**不会覆盖** `editable_roles`；`10` 只负责板块二/三，`12` 只负责板块四至六，两边不重叠。
> **必须带 `--default-character-set=utf8mb4`**：中文 Windows 的 mysql 客户端默认 `gbk`，而脚本是 UTF-8，不指定时中文 COMMENT 转换失败会导致整条 `CREATE TABLE` 被跳过（现象是「执行成功但表没建出来」）。
> **Flyway 优先**：上面的手工命令只在排障或逐条核对时使用。新增结构变更时追加新的 `V13__xxx.sql`，**不要改已发布的 V1–V12**（校验和会变）；`db/sql/` 下的原始脚本保持与迁移内容一致，便于对照。

**已知版本差异**

| 项 | 说明 |
|---|---|
| `SENSITIVE` 保留字 | 自 MySQL 9.0 起 `SENSITIVE` 是保留字（8.0 不是）。敏感级别列已改名 `sensitive_level`，**不要改回 `sensitive`**，否则建表与 MyBatis-Plus 生成的 SQL 都会报 1064。 |
| `VALUES()` 弃用 | 种子里 `ON DUPLICATE KEY UPDATE col = VALUES(col)` 在 MySQL 8.0.20+ 会告警（未来版本将移除），当前不影响执行；升级到移除该语法的版本前需改为 `AS new` 别名写法。 |
| 实测版本 | 已在 MySQL 9.7.0 上跑通全部脚本与接口；`docker-compose.yml` 指定的是 8.0.32，两者均兼容。 |

开发种子仅在专用测试库装载。重跑 `09` 会重置示例账号密码；生产升级单独执行结构脚本。初始化后可运行 [基础数据核对 SQL](src/test/resources/db/check_basic_data.sql)，检查账号归属、在读班级、审核人、字段归属、状态和 JSON，各项预期为零。

## 九、启动与测试

### IntelliJ IDEA

1. `File > Open` 选择 **`backend/pom.xml`**，以 Maven 项目导入（工程根即 `backend/`，不要再把仓库根目录当 Maven 根）。
2. `Project Structure > Project SDK` 选 JDK 17，`Language level` 选 17。
3. `Settings > Build > Compiler > Annotation Processors` 勾选 **Enable annotation processing**，否则 Lombok 不生效。
4. 运行 `com.college.growth.GrowthPlatformApplication`。

### 命令行

命令均在**本目录（`backend/`）**执行：

| 命令 | 作用 |
|---|---|
| `mvn -q compile` | 仅编译，快速验证改动 |
| `mvn spring-boot:run` | 启动服务（默认 8080） |
| `mvn test` | 运行单元测试（50 个测试类 / 323 条用例） |
| `mvn clean package` | 编译 + 测试 + 打包 |
| `java -jar target/student-growth-platform.jar` | 运行打包产物 |

改端口：`SERVER_PORT=18080 mvn spring-boot:run`。

若习惯在仓库根目录敲命令，加 `-f` 指向 POM 即可，效果相同（产物仍生成在 `backend/target/`）：

```bash
mvn -f backend/pom.xml clean package
```

### 启动后验证

```bash
BASE=http://127.0.0.1:8080/api

# 0) 健康检查：除 /auth/login 外唯一免令牌的入口
curl $BASE/actuator/health

# 1) 登录拿令牌（演示账号密码统一 Passw0rd!）
login() { curl -s -X POST $BASE/auth/login -H "Content-Type: application/json" \
  -d "{\"username\":\"$1\",\"password\":\"Passw0rd!\"}" \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'; }
STU=$(login 2024010101); COU=$(login cou9001); ADMIN0=$(login admin0)
echo "令牌长度 ${#STU}"

# 2) 当前登录用户
curl $BASE/auth/me -H "Authorization: Bearer $STU"

# 3) 不带令牌：401 / EC-40101；伪造 X-User-Role 头同样无效
curl "$BASE/sections/basic/1001?academicYear=2025-2026-1"

# 4) 详情：未建档时返回 DRAFT + 16 条 fieldMeta，fields 为空
curl "$BASE/sections/basic/1001?academicYear=2025-2026-1" -H "Authorization: Bearer $STU"

# 5) 保存草稿
curl -X PUT "$BASE/sections/basic/1001" \
  -H "Content-Type: application/json" -H "Authorization: Bearer $STU" \
  -d '{"academicYear":"2025-2026-1","fields":{"phone":"13800138000","email":"lin@example.edu.cn"}}'

# 6) 越权写学号：403 / EC-40301，details 指出 basic.studentNo
curl -X PUT "$BASE/sections/basic/1001" \
  -H "Content-Type: application/json" -H "Authorization: Bearer $STU" \
  -d '{"academicYear":"2025-2026-1","fields":{"studentNo":"2023010199"}}'

# 7) 待审列表：辅导员只看本班；无授权管理员返回 403 / EC-40302
curl "$BASE/review/tasks?academicYear=2025-2026-1" -H "Authorization: Bearer $COU"
curl "$BASE/review/tasks?academicYear=2025-2026-1" -H "Authorization: Bearer $ADMIN0"

# 8) 登出后复用同一令牌：401 / EC-40101
curl -X POST $BASE/auth/logout -H "Authorization: Bearer $STU"
curl $BASE/auth/me -H "Authorization: Bearer $STU"
```

> **学年要显式传**：不传时后端取当前学年（如 `2026-2027-1`），而种子数据在 `2025-2026-1`，待审列表会因学年不同返回空页——这不是权限问题。
> **审核归属**：需先有 `basic.classId` 且 `org_class.counselor_user_id` 等于该辅导员的 `sys_user.id`，否则一律 `403 / EC-40302`。

## 十、扩展指引

**实现一个板块的业务**（以基本信息为例）：

1. 补建表脚本，板块实例统一用 `common/profile/entity/ArcProfile`，不要各板块复制一份。
2. 在 `XxxSectionServiceImpl` 里实现详情与保存，遵守「仅 DRAFT / RETURNED 可写」。
3. 字段校验优先走定义表标识，DTO 注解只做接口层兜底。
4. 提交时先做板块级校验，再调用 `ProfileWorkflowService.submit(...)`；**不要自己改 `status`、不要自己写状态日志**。
5. 用 curl 或集成测试验证正常路径、校验失败、状态冲突三类分支。

**加字段**：只加一条 `arc_field_def` 数据（含 validator 与 rule_json），并在 `openapi.yaml` 的示例里补值；后端 DTO、校验器、前端渲染都不需要改——保存接口的入参是 `{academicYear, fields}` 映射。

**加板块**：复制任一同构板块的类改名，在 `SectionCodeEnum` 加枚举，路由自动可用；审核无需另写，接入 `ProfileWorkflowService` 即可被 `/review/**` 纳管。

**加复杂查询**：在 `src/main/resources/mapper/<模块>/` 下建 XML，禁止在 Service 里拼 SQL。

## 十一、注意事项

- **启动不依赖数据库**。连接池懒加载，MySQL 未起也能启动；此时 `/api/actuator/health` 的 `db` 为 `DOWN`，属正常现象。
- **跨域**：后端未配置 CORS，前端通过 Vite 代理走同源请求。不要用浏览器直连 `8080`，若确需跨域，另加 `CorsConfiguration` 并写进契约说明。
- **`target/` 已被忽略**，不要提交；`mvn clean` 会清掉产物。
- **端口占用**：`SERVER_PORT` 覆盖即可，不要改 `application.yml` 里的默认值。
- **中文乱码**：先确认库表是 `utf8mb4`，再看连接串是否带 `characterEncoding=utf8`。
- **不要换库**：改用 PostgreSQL 需重做方言适配与全部脚本，确认前一律按 MySQL 实现。
- **登录与数据权限分两步看**：请求层由 `JwtAuthFilter` 统一拦未登录（`EC-40101` / `EC-40102`）；业务层再由各 Service 校验「这个 `studentId` 是不是你本人 / 你班」。过了鉴权不等于有数据权限，新增接口时两步都不能省。
- **令牌密钥必须覆盖**：`JWT_SECRET` 的默认值只够本地联调，生产环境不覆盖等于任何人都能自签令牌。
- **吊销名单 fail-open**：Redis 不可用时登出不会立即生效（令牌最多活到 `exp`），这是为可用性做的取舍；不要把校验整体去掉来「解决」Redis 抖动。
- **附件默认落临时目录**：未配置 `FILE_DIR` 时重启即丢，生产/compose 必须挂持久卷。

## 十二、技术约定

1. **模块边界**：新模块放 `com.college.growth.<module>`，结构对齐现有板块；跨模块只经 Service 接口。
2. **命名避让**：字段定义管理放在 `config/field`，避免与 Spring 配置包 `com.college.growth.config` 平铺冲突。
3. **字段校验**：规则以 `arc_field_def.validator` 标识存储，代码按标识注册校验器，禁止把某字段规则硬编码在接口里。
4. **错误码**：只从 `ResultCode` 取，不新增散落字符串；新增码值须同步 `openapi.yaml`。
5. **状态流转**：严格按五状态机，不新增状态；只能调用 `ProfileWorkflowService`，禁止板块直接改 `status`。状态变更、变更日志（`arc_change_log`）与审计日志（`sys_audit_log`）必须同一事务。
6. **数据访问**：单表用 MyBatis-Plus，复杂查询写 XML；禁止在 Service 拼 SQL。
7. **敏感数据**：身份证、手机、压力自评、重大事件按敏感级别在接口层剔除或脱敏；日志禁止打印明文敏感字段。
8. **数据库脚本**：`src/main/resources/db/sql/{两位序号}_{动作}_{对象}.sql`，序号连续不跳号，已执行脚本禁止修改；结构变更同步新增 Flyway 迁移。
9. **认证与授权**：新增接口默认要求令牌（`JwtAuthFilter` 全局生效），确需匿名时在 `PUBLIC_PATHS` 显式登记并说明理由；授权一律在 Service 层用 `UserContext` 判定，禁止把权限判断写进 Controller 或前端。
10. **密码与令牌**：口令只存 PBKDF2 摘要（`pbkdf2$迭代$salt$hash`），任何日志、异常文案、审计记录不得出现明文或摘要；令牌只经 `Authorization` 头传递，不落 URL、不落 Cookie。
