# 阶段 C UAT 与上线检查清单

> 记录时间：2026-11-28；2026-11-29 复核并订正数字。状态：工程基线完成（五容器、Flyway、CI、200 并发压测均已落地），剩余完整安全扫描、MinIO 备份恢复演练与三方 UAT 签字。

## 一、环境

| 项 | 值 |
|---|---|
| 后端 | `http://127.0.0.1:8080/api`（compose 的 `growth-backend`）；Nginx 入口 `http://127.0.0.1:80` |
| 前端构建 | `frontend/dist`，由 `growth-nginx` 托管 |
| 数据库 | MySQL 8.0.32 @ `127.0.0.1:3306` / `student_growth`（compose 内 `mysql:3306`） |
| Flyway | V1 baseline + V2 stage-c schema + V3 auth session，全新库自动执行、存量库 baseline 0 后增量 |
| 容器编排 | 五容器 5/5 healthy（复核时间 2026-11-29） |

> 早期清单在临时后端（18080）与临时库（3307）上执行，本节数字已按当前 compose 基线复核；功能性结论不变。

## 二、功能 UAT 清单

| # | 场景 | 结果 | 证据 |
|---|---|---|---|
| 1 | 学生登录、六板块填报/提交/撤回 | 通过 | e2e-life/career/mentor |
| 2 | COU 审核通过/退回、退回意见可见 | 通过 | e2e 与 B 系列冒烟 |
| 3 | 字段定义、只读/可编辑角色 | 通过 | A2 冒烟 |
| 4 | 组织/账号/批量开通 | 通过 | A1 冒烟 |
| 5 | 学生导入（预览/部分成功/回执） | 通过 | A3 冒烟 |
| 6 | 成绩/证书/竞赛与认定 | 通过 | A4 冒烟 |
| 7 | 单人 PDF、五项水印、过期 | 通过 | A5 冒烟 |
| 8 | 审计/登录日志/敏感加密 | 通过 | A6 冒烟 |
| 9 | 临时授权申请/审批/到期/撤销 | 通过 | B1 冒烟 |
| 10 | 变更记录/申诉 | 通过 | B2 冒烟 |
| 11 | 班级 Excel/敏感列审批 | 通过 | B3 冒烟 + openpyxl |
| 12 | 字典停用/历史显示 | 通过 | B4 冒烟 |
| 13 | 通知/自动保存 | 通知通过；自动保存需手工验收 | B5 冒烟 |
| 14 | 归档解冻/MENTOR 更正 | 通过 | B6 冒烟 |
| 15 | 附件上传/下载/审计 | 通过 | B6b 冒烟 |

## 三、工程验收

| 项 | 结果 |
|---|---|
| 后端单测 | 290 项，0 失败，2 跳过（46 个测试类） |
| 前端 type-check/check:nav/smoke:mock/build | 全部通过（smoke 96 项断言） |
| 权限矩阵 13 条 | `scripts/permission-matrix.ps1` 13/13 |
| 安全冒烟 6 条 | `scripts/security-smoke.ps1` 6/6 |
| 性能验收（200 并发 10min） | 1,740,392 请求 / 0 失败 / 2,897 QPS / p95 127.8ms |
| 数据一致性 | 5 项异常均为 0 |
| Flyway 全新库 | 成功，31 张业务表 + history，主表 51 字段 |
| Flyway 存量库 | baseline 0 + V1，4 名学生数据保留 |
| 五容器 compose | 已启动，5/5 healthy；Nginx/MinIO/MySQL/Redis 验证通过 |
| CI | 已执行通过：backend / frontend / compose-config / api-drift 四个 job success |

## 四、未完成 / 需签字

- [x] 200 并发持续 10 分钟：1,740,392 请求、0 失败、2,897 QPS、p95 127.8ms、p99 175.1ms。
- [ ] 完整安全扫描（依赖漏洞、XSS/CSRF 系统扫描、弱口令策略）。
- [x] 五容器实际启动（5/5 healthy，Nginx/MinIO/MySQL/Redis 已验证）。
- [ ] MinIO 实际接入与备份恢复演练。
- [x] 30 张表补齐（31 张业务表 = 30 规划 + notification）。
- [x] 主表字段 51（ACADEMIC 8）。
- [ ] 自动保存 35 秒浏览器级验收。
- [ ] 学院/辅导员/学生三方 UAT 签字。
