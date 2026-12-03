package com.college.growth.interest.util;

import com.college.growth.interest.common.InterestConstants;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.profile.FieldValueCodec;
import com.college.growth.common.result.FieldErrorDetail;
import com.college.growth.common.result.ResultCode;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 兴趣特长板块工具方法。
 */
public final class InterestSectionUtils {

    /** 原表四类兴趣；值直接存中文，历史标签（摄影、音乐等）仍在旧的 hobbies 字段中只读保留。 */
    private static final Set<String> CATEGORY_VALUES = Set.of("文艺", "体育", "科技", "其他");

    private InterestSectionUtils() {
    }

    /**
     * 生成板块实例唯一键：板块编码 + 学生 + 学年。
     *
     * <p>建档时用于判重（已存在则跳过，不重复创建）。</p>
     */
    public static String buildSectionKey(Long studentId, String academicYear) {
        return InterestConstants.SECTION_CODE + ":" + studentId + ":" + academicYear;
    }

    /**
     * 判断是否选择了"其他"兴趣项，选择时必须填写描述（interest.hobbyDesc）。
     */
    public static boolean containsOtherOption(List<?> hobbies) {
        return hobbies != null && hobbies.stream().anyMatch(value -> value instanceof String text
                && ("OTHER".equalsIgnoreCase(text.strip()) || "其他".equals(text.strip())));
    }

    public static void validateFields(Map<String, Object> fields) {
        validateCategories(fields.get("categories"));
        Object value = fields.get("hobbies");
        if (value == null) {
            return;
        }
        // 旧字段只读保留，继续按旧口径校验，保证存量档案重新提交时不被误拦。
        if (!(value instanceof List<?> hobbies) || hobbies.size() > 5
                || hobbies.stream().anyMatch(item -> !(item instanceof String text) || text.isBlank())) {
            throw invalid("hobbies", "FORMAT", "兴趣爱好最多 5 项，每项须为非空文本");
        }
        if (containsOtherOption(hobbies)
                && (!(fields.get("hobbyDesc") instanceof String text) || FieldValueCodec.toText(text).isBlank())) {
            throw invalid("hobbyDesc", "REQUIRED", "选择其他兴趣时请填写兴趣描述");
        }
    }

    /**
     * 四类兴趣多选校验：只允许文艺 / 体育 / 科技 / 其他，且不能重复。
     *
     * <p>字段定义的 STRING_LIST 已经做过类型与选项校验；这里再补一条跨字段语义校验，
     * 防止管理员误清空 options_json 后任意文本被写进统计字段。</p>
     */
    private static void validateCategories(Object value) {
        if (value == null) {
            return;
        }
        if (!(value instanceof List<?> categories) || categories.size() > CATEGORY_VALUES.size()) {
            throw invalid("categories", "FORMAT", "兴趣类别必须是文艺 / 体育 / 科技 / 其他中的若干项");
        }
        Set<String> seen = new java.util.HashSet<>();
        for (Object item : categories) {
            if (!(item instanceof String text) || !CATEGORY_VALUES.contains(text.strip())
                    || !seen.add(text.strip())) {
                throw invalid("categories", "ENUM", "兴趣类别只能是文艺 / 体育 / 科技 / 其他，且不能重复");
            }
        }
    }

    private static BusinessException invalid(String field, String reason, String message) {
        return new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, message,
                List.of(new FieldErrorDetail(InterestConstants.FIELD_PREFIX + field, reason, message)));
    }
}
