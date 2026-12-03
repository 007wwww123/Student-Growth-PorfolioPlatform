-- =====================================================================
-- 脚本 36：学生资助填报与认定 + 六板块原表字段对齐
--
-- 对应《学生资助填报与认定修改方案》：
--   1. 资助来源改为学生可填（可多选、可留空），辅导员在审核中修正并留痕；
--   2. 新增辅导员认定结论「是否需资助」（待判断 / 需资助 / 无需资助）；
--   3. 生活心理按原表对齐参与度、作息、运动、个性、经济自评、整体情绪，
--      压力自评改为 1–10 分，压力来源取原表七项且允许全选；
--   4. 兴趣特长改为文艺 / 体育 / 科技 / 其他四类，并保留旧兴趣标签只读；
--   5. 职业规划增加考公／考编、意向省市；
--   6. 导师寄语增加学生可见的自由文本「谈话主题／阶段性评价」。
--
-- 幂等：字段定义使用 INSERT ... ON DUPLICATE KEY UPDATE；
--       新增列使用 information_schema 判断后再 ALTER，可重复执行。
-- 注意：本脚本会一次性把存量 life.stressScore 从旧 1–5 分制换算到 1–10 分制，
--       换算后不再能区分“旧分”与“新分”，因此只允许执行一次（Flyway 天然保证）。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 一、生活心理（LIFE）
-- ---------------------------------------------------------------------

-- 资助来源：学生填报（可多选、可留空）；辅导员在审核时通过专用接口修正。
-- 保留历史值作为可选选项，避免存量档案在重新提交时被 STRING_LIST 校验拦截。
UPDATE arc_field_def
SET field_name             = '资助来源',
    field_type             = 'MULTI_SELECT',
    required               = 0,
    source                 = 'STU',
    visible_roles          = 'STU,COU',
    editable_roles         = 'STU,COU',
    default_editable_roles = 'STU,COU',
    validator              = 'STRING_LIST',
    rule_json              = NULL,
    options_json           = '[{"value":"助学贷款","label":"助学贷款"},{"value":"助学金","label":"助学金"},{"value":"勤工俭学","label":"勤工俭学"},{"value":"国家助学金","label":"国家助学金（历史）"},{"value":"勤工助学","label":"勤工助学（历史）"},{"value":"临时困难补助","label":"临时困难补助（历史）"}]',
    sort_no                = 70,
    status                 = 1,
    remark                 = '学生可多选，允许留空；辅导员审核时可修正并留痕',
    updated_at             = CURRENT_TIMESTAMP
WHERE field_code = 'life.aidSource';

-- 辅导员认定结论：空值在详情接口按「待判断」展示，独立于学生自评与资助来源。
INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1413, 'LIFE', 'life.aidNeed', '资助认定结论', 'SELECT', 0, 'COU', 'STU,COU', 'COU', 'COU',
        'ENUM', NULL,
        '[{"value":"PENDING","label":"待判断"},{"value":"NEED","label":"需资助"},{"value":"NO_NEED","label":"无需资助"}]',
        0, 75, 1, '辅导员填写；空值按待判断展示，学生只读')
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

-- 参与度、作息、运动、经济自评、整体情绪：按原表口径，旧值保留为停用选项（可回显、不可新选）。
UPDATE arc_field_def
SET options_json = '[{"value":"CORE","label":"核心骨干"},{"value":"ACTIVE","label":"积极参与"},{"value":"OCCASIONAL","label":"偶尔参与"},{"value":"HIGH","label":"高（历史）","disabled":true},{"value":"MID","label":"中（历史）","disabled":true},{"value":"LOW","label":"低（历史）","disabled":true}]',
    remark       = '原表：核心骨干 / 积极参与 / 偶尔参与',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.orgLevel';

UPDATE arc_field_def
SET options_json = '[{"value":"REGULAR","label":"规律"},{"value":"LATE_NIGHT","label":"经常熬夜"},{"value":"EARLY","label":"早睡早起（历史）","disabled":true},{"value":"NORMAL","label":"规律（历史）","disabled":true},{"value":"LATE","label":"晚睡（历史）","disabled":true}]',
    remark       = '原表：规律 / 经常熬夜',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.sleepHabit';

UPDATE arc_field_def
SET options_json = '[{"value":"LOVE","label":"热爱运动"},{"value":"SOMETIMES","label":"偶尔运动"},{"value":"DISLIKE","label":"不喜欢运动"},{"value":"NONE","label":"不运动（历史）","disabled":true},{"value":"LOW","label":"每周 1–2 次（历史）","disabled":true},{"value":"MID","label":"每周 3–4 次（历史）","disabled":true},{"value":"HIGH","label":"每周 5 次以上（历史）","disabled":true}]',
    remark       = '原表：热爱运动 / 偶尔运动 / 不喜欢运动',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.exerciseFreq';

UPDATE arc_field_def
SET options_json = '[{"value":"WORRY_FREE","label":"无忧"},{"value":"NORMAL","label":"一般"},{"value":"NEED_AID","label":"需资助"},{"value":"GOOD","label":"良好（历史）","disabled":true},{"value":"TIGHT","label":"紧张（历史）","disabled":true}]',
    remark       = '原表：无忧 / 一般 / 需资助',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.econSelf';

UPDATE arc_field_def
SET options_json = '[{"value":"OPTIMISTIC","label":"积极乐观"},{"value":"STABLE","label":"平稳"},{"value":"SOMETIMES_ANXIOUS","label":"偶尔焦虑"},{"value":"LOW","label":"情绪低落"},{"value":"GOOD","label":"良好（历史）","disabled":true},{"value":"FAIR","label":"一般（历史）","disabled":true}]',
    remark       = '原表：积极乐观 / 平稳 / 偶尔焦虑 / 情绪低落；情绪低落且压力≥7 触发关注标记',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.mood';

-- 旧个性描述保留只读，新增「个性类型 + 其他补充」对齐原表。
UPDATE arc_field_def
SET field_name             = '个性描述（历史）',
    required               = 0,
    editable_roles         = '',
    default_editable_roles = '',
    sort_no                = 50,
    remark                 = '旧版自由文本，保留只读；新填报请使用个性类型与其他个性',
    updated_at             = CURRENT_TIMESTAMP
WHERE field_code = 'life.personality';

INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1414, 'LIFE', 'life.personalityType', '个性', 'SELECT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'ENUM', NULL,
        '[{"value":"EXTROVERT","label":"外向活泼"},{"value":"INTROVERT","label":"内向安静"},{"value":"OTHER","label":"其他"}]',
        0, 51, 1, '原表：外向活泼 / 内向安静 / 其他'),
       (1415, 'LIFE', 'life.personalityOther', '其他个性说明', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":100}', NULL, 0, 52, 1, '选择「其他」时补充说明')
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

-- 压力自评：1–10 分。TEXT_LEN 放宽到 2 位以容纳 10，语义区间由 LifeSectionUtils 校验。
UPDATE arc_field_def
SET field_name = '压力自评',
    required   = 1,
    validator  = 'TEXT_LEN',
    rule_json  = '{"maxLen":2}',
    remark     = '整数 1–10；原始值仅学生本人可见，辅导员只看 careFlag',
    updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'life.stressScore';

-- 压力来源：原表七项，允许全部勾选。
UPDATE arc_field_def
SET options_json = '[{"value":"学业","label":"学业"},{"value":"人际","label":"人际"},{"value":"经济","label":"经济"},{"value":"家庭","label":"家庭"},{"value":"就业","label":"就业"},{"value":"恋爱","label":"恋爱"},{"value":"其他","label":"其他"}]',
    validator    = 'STRING_LIST',
    rule_json    = NULL,
    remark       = '原表七项，允许全部勾选',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.stressSource';

-- 存量 1–5 分制换算为 1–10 分制：2/4/6/8/10，保持“高位等于原 4–5 分”的相对含义。
UPDATE arc_profile_item
SET value_text = CASE value_text
                     WHEN '1' THEN '2'
                     WHEN '2' THEN '4'
                     WHEN '3' THEN '6'
                     WHEN '4' THEN '8'
                     WHEN '5' THEN '10'
                     ELSE value_text
                 END,
    updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'life.stressScore'
  AND value_text IN ('1', '2', '3', '4', '5');

UPDATE arc_profile_item
SET pending_text = CASE pending_text
                       WHEN '1' THEN '2'
                       WHEN '2' THEN '4'
                       WHEN '3' THEN '6'
                       WHEN '4' THEN '8'
                       WHEN '5' THEN '10'
                       ELSE pending_text
                   END,
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'life.stressScore'
  AND pending_text IN ('1', '2', '3', '4', '5');

-- ---------------------------------------------------------------------
-- 二、兴趣特长（INTEREST）
-- ---------------------------------------------------------------------

-- 旧兴趣标签保留只读：历史值（摄影、音乐等）继续可见，但不再作为新填报入口。
UPDATE arc_field_def
SET field_name             = '兴趣爱好（历史标签）',
    required               = 0,
    editable_roles         = '',
    default_editable_roles = '',
    sort_no                = 60,
    remark                 = '旧版兴趣标签，保留历史值只读；新填报使用四类兴趣',
    updated_at             = CURRENT_TIMESTAMP
WHERE field_code = 'interest.hobbies';

INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1305, 'INTEREST', 'interest.categories', '兴趣类别', 'MULTI_SELECT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'STRING_LIST', NULL,
        '[{"value":"文艺","label":"文艺"},{"value":"体育","label":"体育"},{"value":"科技","label":"科技"},{"value":"其他","label":"其他"}]',
        0, 10, 1, '原表：文艺 / 体育 / 科技 / 其他，四类多选'),
       (1306, 'INTEREST', 'interest.artHobbies', '文艺类具体爱好', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":200}', NULL, 0, 20, 1, '如：摄影、音乐、绘画'),
       (1307, 'INTEREST', 'interest.sportsHobbies', '体育类具体爱好', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":200}', NULL, 0, 30, 1, '如：篮球、跑步'),
       (1308, 'INTEREST', 'interest.techHobbies', '科技类具体爱好', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":200}', NULL, 0, 40, 1, '如：编程、机器人'),
       (1309, 'INTEREST', 'interest.otherHobbies', '其他类具体爱好', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":200}', NULL, 0, 50, 1, '选择「其他」时填写')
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

UPDATE arc_field_def
SET field_name = '具体描述', sort_no = 70, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'interest.hobbyDesc';

UPDATE arc_field_def
SET sort_no = 80, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'interest.skills';

UPDATE arc_field_def
SET sort_no = 90, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'interest.ideal';

-- ---------------------------------------------------------------------
-- 三、职业规划（CAREER）
-- ---------------------------------------------------------------------

-- 增加「考公／考编」，同时按原表对齐其余选项文案；历史英文码保持不变。
UPDATE arc_field_def
SET options_json = '[{"value":"POSTGRAD","label":"国内考研"},{"value":"OVERSEAS","label":"出国深造"},{"value":"EMPLOY","label":"直接就业"},{"value":"CIVIL_SERVICE","label":"考公／考编"},{"value":"STARTUP","label":"创业"},{"value":"UNDECIDED","label":"暂未明确"}]',
    remark       = '原表：国内考研 / 出国深造 / 直接就业 / 考公考编 / 创业 / 暂未明确',
    updated_at   = CURRENT_TIMESTAMP
WHERE field_code = 'career.intention';

INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1506, 'CAREER', 'career.province', '意向省份', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":32}', NULL, 0, 40, 1, '与心仪行业、岗位分别保存'),
       (1507, 'CAREER', 'career.city', '意向城市', 'TEXT', 0, 'STU', 'STU,COU', 'STU', 'STU',
        'TEXT_LEN', '{"maxLen":32}', NULL, 0, 50, 1, '与心仪行业、岗位分别保存')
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

UPDATE arc_field_def
SET sort_no = 60, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'career.plan';

UPDATE arc_field_def
SET sort_no = 70, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'career.support';

-- ---------------------------------------------------------------------
-- 四、导师寄语（MENTOR）
-- ---------------------------------------------------------------------

-- 原「谈话主题」是分类，改名为「谈话分类」，避免与新自由文本主题混淆。
UPDATE arc_field_def
SET field_name = '谈话分类', updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'mentor.topic';

-- 学生可见的自由文本：谈话主题／阶段性评价。
INSERT INTO arc_field_def (id, section_code, field_code, field_name, field_type, required, source,
                           visible_roles, editable_roles, default_editable_roles, validator, rule_json,
                           options_json, sensitive_level, sort_no, status, remark)
VALUES (1607, 'MENTOR', 'mentor.subject', '谈话主题／阶段性评价', 'TEXTAREA', 1, 'COU', 'STU,COU', 'COU', 'COU',
        'TEXT_LEN', '{"minLen":2,"maxLen":500}', NULL, 0, 15, 1, '学生可见；新追加记录必填，历史记录可空')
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

-- 谈话记录子表增加 subject；MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断。
SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'arc_mentor_note'
      AND COLUMN_NAME = 'subject'
);
SET @ddl := IF(
    @col_exists = 0,
    'ALTER TABLE arc_mentor_note ADD COLUMN subject VARCHAR(500) NOT NULL DEFAULT '''' COMMENT ''谈话主题／阶段性评价，学生可见'' AFTER talk_date',
    'SELECT ''arc_mentor_note.subject already exists'' AS skipped'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------
-- 五、基本信息（BASIC）：身份证号可选（与 V7 同一口径，便于独立升级老库）
-- ---------------------------------------------------------------------
UPDATE arc_field_def
SET required = 0, updated_at = CURRENT_TIMESTAMP
WHERE field_code = 'basic.idCard';

-- 自检：六板块字段数（BASIC 16 / ACADEMIC 8 / INTEREST 9 / LIFE 15 / CAREER 7 / MENTOR 7）
SELECT section_code, COUNT(*) AS fields, SUM(required = 1) AS required_fields
FROM arc_field_def
WHERE status = 1
GROUP BY section_code
ORDER BY FIELD(section_code, 'BASIC', 'ACADEMIC', 'INTEREST', 'LIFE', 'CAREER', 'MENTOR');
