-- =====================================================================
-- 脚本 42：导入范围收敛（管理员跨班、辅导员只导本班）与首登改密回填
--
-- 背景一：辅导员跨班导入后必然「无权访问该学生的档案」。
--   旧实现用 canManageSystem()（系统管理位）放行班级校验，而查看走
--   StudentClassService.requireStudentScope，只认本人带班 / 管理员临时授权 /
--   查阅员。系统管理位本不扩大业务数据范围（CurrentUser 类注释即此口径），
--   导入却认了它，于是出现「导入成功、打开却 403」。
--
--   本次把口径统一为：可导入班级 ⊆ 可查看班级
--     role = 'ADMIN' → 全部启用班级（管理员本职：开通账号、导入学生）
--     role = 'COU'   → 仅 counselor_user_id = 本人的班级（持 sysAdmin 位也一样）
--     其他角色        → 不可导入
--   跨班导入统一由管理员执行；新辅导员由管理员开通账号并在班级台账里绑定班级。
--
-- 背景二：旧镜像导入的学生账号 must_change_password = 0，与「初始密码是身份证
--   后六位、首次登录必须改密」的既定口径不符——这类口令可推导（知道学号就能
--   算出密码）。代码侧已在导入时置 1，这里回填历史数据。
--
-- 幂等：建列先查 information_schema；回填只处理「仍是 0 且从未改过密」的行，
--       重复执行不会把学生已经改完的密码又判成一次「必须改密」。
-- =====================================================================

SET @col_exists := (SELECT COUNT(*)
                    FROM information_schema.columns
                    WHERE table_schema = DATABASE()
                      AND table_name = 'sys_import_task'
                      AND column_name = 'class_codes');
SET @ddl := IF(@col_exists = 0,
               'ALTER TABLE sys_import_task ADD COLUMN class_codes VARCHAR(512) NULL COMMENT ''本次导入涉及的班级编码，逗号分隔'' AFTER file_name',
               'SELECT ''sys_import_task.class_codes 已存在，跳过 ALTER'' AS note');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 回填：只动「导入产生（sync_source = MANUAL）且从未改过密」的学生账号。
-- 加 password_changed_at IS NULL 是为了不把已改密的学生重新拉回强制改密流程。
UPDATE sys_user u
    JOIN stu_student s ON s.id = u.id
SET u.must_change_password = 1
WHERE u.role = 'STU'
  AND u.must_change_password = 0
  AND u.password_changed_at IS NULL
  AND s.sync_source = 'MANUAL';

-- 自检（期望：class_codes 列存在；无「MANUAL 且未改密却仍为 0」的账号）
-- SELECT COUNT(*) AS pending_first_login FROM sys_user u JOIN stu_student s ON s.id = u.id
--  WHERE u.role = 'STU' AND u.must_change_password = 0
--    AND u.password_changed_at IS NULL AND s.sync_source = 'MANUAL';
