-- 单人档案导出由 PDF 改为 Excel：权限码同步更名，避免留下无法再命中的历史权限点。
-- 历史导出任务保持原 task_type（旧文件确实是 PDF），只更新列注释，新任务写 PROFILE_EXCEL。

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

-- PDF 专用配置项已无消费方（Excel 用页脚标注保密信息），随 PDF 渲染一并清掉。
DELETE FROM sys_config WHERE config_key = 'export.watermark';
