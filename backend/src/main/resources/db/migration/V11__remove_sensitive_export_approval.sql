-- 敏感列导出改为页面二次确认，不再需要管理员审批：
-- 移除审批权限点与角色授权；历史 sys_approval(EXPORT_SENSITIVE) 记录保留用于追溯。

DELETE FROM sys_role_permission WHERE permission_code = 'export:sensitive:approve';

DELETE FROM sys_permission WHERE code = 'export:sensitive:approve';
