-- 脚本 38：单人档案导出由 PDF 改为 Excel
-- 与 Flyway V10 一致：权限码更名、导出任务类型注释更新、清掉 PDF 专用水印配置。
-- 已发布的 15 / 20 / 30 / 34 保持原样，便于与 V1 基线对照；手工初始化时按顺序执行到本脚本即可。

UPDATE sys_permission
SET code = 'export:profile:excel',
    name = '单人 Excel',
    description = '本人/本班单人档案 Excel'
WHERE code = 'export:profile:pdf';

UPDATE sys_role_permission
SET permission_code = 'export:profile:excel'
WHERE permission_code = 'export:profile:pdf';

ALTER TABLE sys_export_task
    MODIFY COLUMN task_type VARCHAR(32) NOT NULL COMMENT 'PROFILE_EXCEL';

DELETE FROM sys_config WHERE config_key = 'export.watermark';
