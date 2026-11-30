-- =====================================================================
-- 脚本 32：清理没有候选值的「待确认」残留
--
-- 现象：学生端基本信息长期显示「待确认修改」，但看不到要改成什么，
-- 辅导员点「确认生效 / 驳回」都会失败（EC-40902 历史申请缺少候选值）。
--
-- 原因：早期实现只把 arc_profile_item.confirm_status 置为 PENDING，
-- pending_text / pending_json 两列都没有写值（SQL NULL）。此后
--   · 读取侧按 confirm_status 判定「有待确认值」，于是仍会展示；
--   · 处理侧要求候选值非空，于是确认与驳回都走不通；
--   · 学生再次修改时又被「已有待确认值」挡住，记录永久挂起。
--
-- 处理：这类记录的候选值已无法恢复，状态回退为 NONE（等同从未提交过修改），
-- 档案正式值不受影响；学生重新修改会生成一条带候选值的新记录。
-- 代码侧同时收紧 ArcProfileItem#hasPending：候选列全为 NULL 时不再算待确认，
-- 避免同类脏数据再被展示出来。
--
-- 幂等：只更新「状态 PENDING 且两个候选列都为 NULL」的行，可重复执行。
-- =====================================================================

UPDATE arc_profile_item
   SET confirm_status = 'NONE',
       confirmed_by = NULL,
       confirmed_at = NULL
 WHERE confirm_status = 'PENDING'
   AND pending_text IS NULL
   AND pending_json IS NULL;
