-- 脚本 39：敏感列导出不再需要管理员审批
-- 与 Flyway V11 一致：移除审批权限点与角色授权；历史 sys_approval(EXPORT_SENSITIVE) 记录保留。

DELETE FROM sys_role_permission WHERE permission_code = 'export:sensitive:approve';

DELETE FROM sys_permission WHERE code = 'export:sensitive:approve';
