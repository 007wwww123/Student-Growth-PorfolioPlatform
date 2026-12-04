-- =====================================================================
-- 脚本 41：最高权限持有者自救（break-glass）
--
-- 为什么需要这个脚本：super_admin 全系统唯一，且只有它能授予/收回
-- sys_admin、能转交最高权限。如果唯一持有者忘记密码、被锁定、或被
-- 自己停用，系统里就没有任何页面能把权限交出来——平台会被自己的规则
-- 锁在门外。这条 SQL 是最后手段，只允许运维在服务器上直接执行，
-- 不开放任何接口（否则等于绕过「仅最高权限可授权」这条不变量）。
--
-- 用法：
--   1) 把下面 @username 改成需要自救的账号登录名；
--   2) 在数据库主机上执行：
--        mysql -u<user> -p <db> < 41_break_glass_super_admin.sql
--   3) 用临时密码 Passw0rd! 登录，系统会强制改密（must_change_password=1），
--      改完立刻用新密码重新登录，并在账号管理页把管理位转交给真正的维护者。
--
-- 说明：
--   * 只重置密码与解锁，不动角色的业务权限，也不动 sys_admin/super_admin；
--   * token_version + 1，旧令牌（可能被他人持有）下一次请求即失效；
--   * 临时密码哈希是种子账号 Passw0rd! 的派生值，源码里没有任何明文密码。
--
-- 幂等：只有命中的账号被更新，可重复执行；每次重复都会再递增一次
--       token_version，不会产生重复数据。
-- =====================================================================

SET @username := 'admin';

UPDATE sys_user
SET password_hash        = 'pbkdf2$120000$EB/nHxJBdb35jvcLwwI2XQ==$zB8dlDnBFeUuGusb0kOhq8L4v0C/3DOSb4UPtnCGbP0=',
    status               = 1,
    failed_login_count   = 0,
    locked_until         = NULL,
    must_change_password = 1,
    token_version        = COALESCE(token_version, 0) + 1,
    updated_at           = CURRENT_TIMESTAMP
WHERE username = @username
  AND super_admin = 1;

-- 自检（期望 affected = 1；若为 0 说明账号名写错或该账号已不是最高权限持有者）
SELECT ROW_COUNT() AS affected,
       @username   AS reset_username;

SELECT id, username, display_name, role, sys_admin, super_admin, status,
       failed_login_count, locked_until, must_change_password, token_version
FROM sys_user
WHERE username = @username;

-- ---------------------------------------------------------------------
-- 极端情况：唯一的 super_admin 账号已经不存在（被删或改名），
-- 或从来没有执行过 V12 的历史管理员升位。此时先确认「系统里确实
-- 没有任何 super_admin」，再把指定账号直接提升为两位持有者。
-- 默认注释掉，确认需要后再手工放开。
-- ---------------------------------------------------------------------
-- SELECT COUNT(*) AS super_admins FROM sys_user WHERE super_admin = 1;
--
-- SET @promote := '需要提升的登录名';
-- UPDATE sys_user
-- SET sys_admin            = 1,
--     super_admin          = 1,
--     sys_admin_granted_at = CURRENT_TIMESTAMP,
--     token_version        = COALESCE(token_version, 0) + 1,
--     updated_at           = CURRENT_TIMESTAMP
-- WHERE username = @promote
--   AND status = 1
--   AND (SELECT COUNT(*) FROM (SELECT id FROM sys_user WHERE super_admin = 1) t) = 0;

-- 交接完成后请停用引导账号（示例）：
-- UPDATE sys_user SET status = 0, token_version = COALESCE(token_version, 0) + 1
-- WHERE username = 'admin';
