-- =====================================================================
-- 脚本 37：生活心理「重大事件备忘录」改为学生提交、辅导员确认
--
-- 业务口径：
--   学生可以记录入学以来的重要正向 / 负向事件（家庭变故、重大获奖、严重生病、
--   处分等），并上传佐证材料；学生修改先进待确认区，由本班辅导员确认或驳回，
--   确认后才生效。存在未处理的修改申请时，板块不能审核通过。
--
-- 幂等：字段定义使用 INSERT ... ON DUPLICATE KEY UPDATE；UPDATE 可重复执行。
-- =====================================================================

UPDATE arc_field_def
SET field_name             = '重大事件备忘录',
    field_type             = 'TEXTAREA',
    required               = 0,
    source                 = 'STU_CFM',
    visible_roles          = 'STU,COU',
    editable_roles         = 'STU,COU',
    default_editable_roles = 'STU,COU',
    validator              = 'TEXT_LEN',
    rule_json              = '{"maxLen":1000}',
    sensitive_level        = 0,
    sort_no                = 110,
    status                 = 1,
    remark                 = '学生填写并提交修改申请，辅导员确认后生效；记录家庭变故、重大获奖、严重生病、处分等',
    updated_at             = CURRENT_TIMESTAMP
WHERE field_code = 'life.majorEvent';

INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1416, 'LIFE', 'life.majorEventFile', '重大事件佐证材料（可选）', 'FILE', 0, 'STU_CFM',
        'STU,COU', 'STU,COU', 'STU,COU', 'FILE_ID', '{"maxCount":5,"maxBytes":10485760}',
        NULL, 0, 111, 1, '学生上传，提交修改申请，辅导员确认后生效；支持 JPG/PNG/WebP/PDF')
ON DUPLICATE KEY UPDATE
    field_name             = VALUES(field_name),
    field_type             = VALUES(field_type),
    required               = VALUES(required),
    source                 = VALUES(source),
    visible_roles          = VALUES(visible_roles),
    editable_roles         = VALUES(editable_roles),
    default_editable_roles = VALUES(default_editable_roles),
    validator              = VALUES(validator),
    rule_json              = VALUES(rule_json),
    options_json           = VALUES(options_json),
    sensitive_level        = VALUES(sensitive_level),
    sort_no                = VALUES(sort_no),
    status                 = VALUES(status),
    remark                 = VALUES(remark),
    updated_at             = CURRENT_TIMESTAMP;

-- 自检：LIFE 16 个字段；重大事件备忘录为 STU_CFM，学生可见可提交申请
SELECT field_code, field_name, source, visible_roles, editable_roles, validator
FROM arc_field_def
WHERE section_code = 'LIFE'
  AND field_code IN ('life.majorEvent', 'life.majorEventFile');
