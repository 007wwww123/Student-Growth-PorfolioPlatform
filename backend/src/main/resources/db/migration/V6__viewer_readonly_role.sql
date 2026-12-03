-- =====================================================================
-- 脚本 34：查阅员（VIEWER，全院只读）角色与测试账号
--
-- 背景：在 学生（STU）/ 辅导员（COU）/ 管理员（ADMIN）之外新增面向
--       教务处老师与学院领导的查阅角色。该角色登录后与教师端同一套布局，
--       可像老师一样选择学生，但数据范围是「全院学生」，不是仅带班学生。
--
-- 口径：
--   1. 只授予读权限：档案读取、班级信息、字段定义只读、字典只读、
--      变更记录读取、单人 PDF 导出、完成率统计；不授予任何写权限。
--   2. 写接口由后端 ViewerReadOnlyFilter 统一拦截（GET 放行，写请求
--      除本人改密/登出/导出/通知已读外一律 EC-40303），这里不依赖
--      「没授写权限」这一层，避免将来新增写权限点时漏配。
--   3. 数据范围 scope = ALL：全院学生，不按 org_class.counselor_user_id 收口。
--      平台当前为单学院部署（卓越工程师学院），「全院」即全部在读学生。
--   4. 测试账号 viewer9001 / Passw0rd!，仅用于开发与验收环境。
--
-- 幂等：ON DUPLICATE KEY UPDATE，可重复执行；重复执行会把测试账号密码重置为
--       Passw0rd! 并递增 token_version（旧令牌立即失效），便于联调。
-- =====================================================================

INSERT INTO sys_role_permission (role, permission_code, scope)
VALUES ('VIEWER', 'auth:login', 'ALL'),
       ('VIEWER', 'auth:password:self', 'ALL'),
       ('VIEWER', 'org:class:read', 'ALL'),
       ('VIEWER', 'config:field:read', 'ALL'),
       ('VIEWER', 'config:dict:read', 'ALL'),
       ('VIEWER', 'archive:profile:read', 'ALL'),
       ('VIEWER', 'archive:change:read', 'ALL'),
       ('VIEWER', 'export:profile:pdf', 'ALL'),
       ('VIEWER', 'stat:completion:read', 'ALL')
ON DUPLICATE KEY UPDATE scope = VALUES(scope);

INSERT INTO sys_user (id, username, password_hash, display_name, role, student_id, temp_grant, status)
VALUES (9007, 'viewer9001',
        'pbkdf2$120000$EB/nHxJBdb35jvcLwwI2XQ==$zB8dlDnBFeUuGusb0kOhq8L4v0C/3DOSb4UPtnCGbP0=',
        '教务处·查阅员', 'VIEWER', NULL, 0, 1)
ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash),
                        display_name  = VALUES(display_name),
                        role          = VALUES(role),
                        student_id    = VALUES(student_id),
                        temp_grant    = VALUES(temp_grant),
                        status        = VALUES(status),
                        token_version = token_version + 1;

-- 自检（期望：role_permissions = 9，viewer_account = 1）
-- SELECT COUNT(*) AS role_permissions FROM sys_role_permission WHERE role = 'VIEWER';
-- SELECT COUNT(*) AS viewer_account FROM sys_user WHERE role = 'VIEWER' AND status = 1;
