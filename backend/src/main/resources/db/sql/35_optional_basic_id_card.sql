-- 身份证来自学籍，缺失时仍可提交；已有值沿用身份证校验与脱敏。
UPDATE arc_field_def SET required = 0 WHERE field_code = 'basic.idCard';
