package com.college.growth.life.common;

/**
 * 生活心理板块常量。
 *
 * <p>板块编码、字段前缀、接口路径三者必须保持一致，其他位置不得硬编码字符串。</p>
 */
public final class LifeConstants {

    /** 板块编码，写入 arc_profile.section_code。 */
    public static final String SECTION_CODE = "LIFE";

    /** 板块中文名称。 */
    public static final String SECTION_NAME = "生活心理";

    /** 字段编码前缀，如 life.name。 */
    public static final String FIELD_PREFIX = "life.";

    /** 接口基础路径。 */
    public static final String API_BASE_PATH = "/sections/life";

    /** 本板块涉及的物理表。 */
    public static final String TABLE_PROFILE = "arc_profile";

    /** 资助来源字段编码（学生填报、辅导员审核修正）。 */
    public static final String FIELD_AID_SOURCE = "life.aidSource";

    /** 资助认定结论字段编码（仅辅导员填写）。 */
    public static final String FIELD_AID_NEED = "life.aidNeed";

    /** 认定结论：待判断（未填写时的展示值）。 */
    public static final String AID_NEED_PENDING = "PENDING";

    /** 认定结论：需资助。 */
    public static final String AID_NEED_NEED = "NEED";

    /** 认定结论：无需资助。 */
    public static final String AID_NEED_NO_NEED = "NO_NEED";

    private LifeConstants() {
    }
}
