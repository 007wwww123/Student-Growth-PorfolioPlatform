-- =====================================================================
-- 脚本 40：系统管理位（sys_admin）与最高权限（super_admin）
--
-- 背景：平台交付给学院学生自己维护后，这位维护者既是使用者（要填、要提交
--       自己的成长档案），又是系统管理员（要开通账号、维护组织架构、导入
--       学生、审批解冻）。而 ADMIN 角色被刻意设计成「不接触业务数据」：
--       visible_roles / editable_roles 里没有 ADMIN，CurrentUser 要求 ADMIN
--       持 tempGrant 才能读业务数据，前端还会把「ADMIN 且无授权」踢到
--       /admin/permissions。因此把学生的 role 改成 ADMIN 会直接废掉他自己的
--       档案页。
--
-- 结论：不改角色，在角色之上叠加两个布尔位。
--   sys_admin   1=持系统管理位。只增加系统能力（菜单与系统管理接口），
--               不改变任何字段级可见/可编辑与数据范围，学生持位后仍只能
--               读写自己的档案。
--   super_admin 1=最高权限。全系统唯一，可授予/收回他人的 sys_admin、
--               可把自己的最高权限转交出去；必须同时持有 sys_admin。
--   另记 sys_admin_granted_by / sys_admin_granted_at，账号管理页要能看出
--   「谁被授予、谁授的、什么时候授的」。
--
-- 兼容：历史 role='ADMIN' 的账号在建列的同一次执行里自动升位，改造前后行为完全
--       一致，不要求改密码。但「最高权限全系统唯一」是硬约束，所以只把其中
--       **一个**（启用账号里 id 最小的，通常就是种子账号 admin）升为最高权限，
--       其余只拿系统管理位。多个管理员的环境需要时由持最高权限的人逐个转交，
--       绝不能让迁移脚本自己造出两个最高权限。
--
-- 幂等：MySQL 8.0 的 ALTER TABLE 不支持 ADD COLUMN IF NOT EXISTS，这里先查
--       information_schema 再拼动态 SQL；历史 ADMIN 升位挂在「首次建列」的
--       判定上，重复执行不会把已被收回的管理位重新打开。
-- =====================================================================

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'sys_user'
                      AND column_name = 'sys_admin');
-- 记住「本次是否新建了 sys_admin 列」：历史管理员升位只在首次建列时发生。
SET @sys_admin_added := IF(@col_exists = 0, 1, 0);
SET @ddl := IF(@col_exists = 0,
               'ALTER TABLE sys_user ADD COLUMN sys_admin TINYINT NOT NULL DEFAULT 0 COMMENT ''1=持系统管理位'' AFTER temp_grant_expire_at',
               'SELECT ''sys_user.sys_admin 已存在，跳过 ALTER'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'sys_user'
                      AND column_name = 'super_admin');
SET @ddl := IF(@col_exists = 0,
               'ALTER TABLE sys_user ADD COLUMN super_admin TINYINT NOT NULL DEFAULT 0 COMMENT ''1=最高权限，全系统唯一'' AFTER sys_admin',
               'SELECT ''sys_user.super_admin 已存在，跳过 ALTER'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'sys_user'
                      AND column_name = 'sys_admin_granted_by');
SET @ddl := IF(@col_exists = 0,
               'ALTER TABLE sys_user ADD COLUMN sys_admin_granted_by BIGINT NULL COMMENT ''授予人 user_id'' AFTER super_admin',
               'SELECT ''sys_user.sys_admin_granted_by 已存在，跳过 ALTER'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'sys_user'
                      AND column_name = 'sys_admin_granted_at');
SET @ddl := IF(@col_exists = 0,
               'ALTER TABLE sys_user ADD COLUMN sys_admin_granted_at DATETIME NULL COMMENT ''授予时间'' AFTER sys_admin_granted_by',
               'SELECT ''sys_user.sys_admin_granted_at 已存在，跳过 ALTER'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 历史管理员自动升位：改造前它们就是唯一的系统管理入口。
-- 只在 sys_admin 列刚建出来时执行一次；之后重复跑本脚本不会重新打开被收回的位。
-- 最高权限只给一个：优先「启用账号里 id 最小的」，全停用时退化为 id 最小的那个。
SET @bootstrap_id := (SELECT id FROM sys_user
                      WHERE role = 'ADMIN' AND status = 1
                      ORDER BY id ASC LIMIT 1);
SET @bootstrap_id := COALESCE(@bootstrap_id,
                              (SELECT id FROM sys_user WHERE role = 'ADMIN' ORDER BY id ASC LIMIT 1));
SET @ddl := IF(@sys_admin_added = 1,
               CONCAT('UPDATE sys_user SET sys_admin = 1, super_admin = IF(id = ',
                      IFNULL(@bootstrap_id, 0), ', 1, 0) WHERE role = ''ADMIN'''),
               'SELECT ''历史 ADMIN 已升位，跳过'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 自检（期望：每位管理员都同时持有两个位；全系统 super_admin 至多 1 个）
-- SELECT id, username, role, sys_admin, super_admin, sys_admin_granted_by, sys_admin_granted_at
--   FROM sys_user WHERE sys_admin = 1 OR super_admin = 1;
-- SELECT COUNT(*) AS super_admins FROM sys_user WHERE super_admin = 1;
