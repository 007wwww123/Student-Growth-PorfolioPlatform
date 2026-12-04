-- =====================================================================
-- 清理演示数据（V1/V5 种子），保留管理员 admin(id=9003)
--
-- 背景：V5__demo_seed_40_students.sql 是 Flyway 迁移，每次「全新初始化」都会
--       重新种入 1 学院 / 2 专业 / 4 班级 / 40 学生 / 3 辅导员，无法用配置关掉。
--       正式收真实数据前，必须执行本脚本清除，否则台账与统计会混入演示学生。
--
-- 保留：org_college(3001) / org_major(3101,3102) / org_class(2001-2004)（可改名复用）
--        sys_user(9003 'admin') 及全部字段定义、字典、权限配置
-- 删除：stu_student 1001-1040、其档案与业务数据、演示账号
--        9001 cou9001 / 9002 cou9002 / 9004 admin0 / 9005 admin1
--        9006 cou9003 / 9007 viewer9001
--
-- 前置：先跑一次 backup.sh，确认 backups/ 里有两个包
-- 执行：
--   docker exec -i growth-mysql sh -c \
--     'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" student_growth' < clear-demo-data.sql
--
-- 执行后自检（期望 students=0, admins=1, users=1）：
--   SELECT (SELECT COUNT(*) FROM stu_student) students,
--          (SELECT COUNT(*) FROM sys_user WHERE role='ADMIN') admins,
--          (SELECT COUNT(*) FROM sys_user) users;
-- =====================================================================

START TRANSACTION;

-- 1) 演示学生的档案：先删明细，再删主表
--    arc_profile_item 通过 profile_id 关联，库里没有外键，必须显式删
DELETE FROM arc_profile_item
 WHERE profile_id IN (SELECT id FROM arc_profile WHERE student_id BETWEEN 1001 AND 1040);

-- 2) 演示学生的业务数据（学生 ID 1001-1040）
DELETE FROM arc_profile      WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM arc_change_log   WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM arc_mentor_note  WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM arc_rank         WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM arc_certificate  WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM arc_event        WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM sys_export_task  WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM sys_file         WHERE student_id BETWEEN 1001 AND 1040;
DELETE FROM sys_audit_log    WHERE student_id BETWEEN 1001 AND 1040;

-- 3) 学籍主表
DELETE FROM stu_student WHERE id BETWEEN 1001 AND 1040;

-- 4) 演示账号（学生账号 1001-1040 + 辅导员/管理员/查阅员），保留 admin 9003
DELETE FROM sys_user
 WHERE (id BETWEEN 1001 AND 1040)
    OR id IN (9001, 9002, 9004, 9005, 9006, 9007);

-- 5) 班级上悬空的辅导员引用置空，避免组织架构页显示已删除账号
UPDATE org_class SET counselor_user_id = NULL
 WHERE counselor_user_id IN (9001, 9002, 9006);

COMMIT;

-- 6) 自检
SELECT (SELECT COUNT(*) FROM stu_student)                         AS students,
       (SELECT COUNT(*) FROM sys_user WHERE role = 'ADMIN')       AS admins,
       (SELECT COUNT(*) FROM sys_user)                            AS users,
       (SELECT COUNT(*) FROM arc_profile)                         AS profiles;
