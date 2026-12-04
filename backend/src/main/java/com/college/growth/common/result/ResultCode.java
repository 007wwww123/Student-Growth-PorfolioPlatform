package com.college.growth.common.result;

/**
 * 业务错误码。
 *
 * <p>分段规则：{@code EC-} 加五位数字，前三位表示类别，后两位为序号。
 * HTTP 状态码只表达传输层结果，业务码表达具体原因，前端按业务码决定提示文案与后续动作。</p>
 */
public enum ResultCode {

    /** 成功，业务码固定为 0。 */
    SUCCESS("0", 200, "操作成功"),

    REQUEST_BODY_INVALID("EC-40001", 400, "请求格式不正确，请刷新页面重试"),
    PARAM_MISSING("EC-40002", 400, "缺少必要参数"),
    PARAM_INVALID("EC-40003", 400, "参数超出允许范围"),

    UNAUTHORIZED("EC-40101", 401, "登录已失效，请重新登录"),
    TOKEN_EXPIRED("EC-40102", 401, "登录已过期，请重新登录"),
    ACCOUNT_LOCKED("EC-40103", 401, "账号已锁定，请联系管理员"),
    LOGIN_FAILED("EC-40104", 401, "账号或密码错误"),
    ACCOUNT_DISABLED("EC-40105", 401, "账号已停用，请联系管理员"),

    FIELD_NOT_EDITABLE("EC-40301", 403, "该字段由学校维护，无法修改"),
    DATA_SCOPE_DENIED("EC-40302", 403, "无权访问该学生档案"),
    PERMISSION_DENIED("EC-40303", 403, "当前角色无权执行该操作"),
    /**
     * 授权类操作仅限最高权限持有者。
     *
     * <p>与 {@link #PERMISSION_DENIED} 分开：前端要据此提示「请找持最高权限的人转交」，
     * 而不是笼统的「无权操作」。被授予系统管理位的人也不能授予他人。</p>
     */
    SUPER_ADMIN_REQUIRED("EC-40304", 403, "仅最高权限持有者可授予、收回或转交管理位"),
    /** 首次登录未改密：除改密、/auth/me、登出外一律拒绝。 */
    PASSWORD_CHANGE_REQUIRED("EC-40305", 403, "请先修改初始密码"),

    /**
     * 路径不存在。
     *
     * <p>调用方问题，不是服务故障：最常见的原因是前端调用了后端尚未发布的接口
     * （前后端版本不一致）。必须与 {@link #SYSTEM_ERROR} 区分，否则会被误报成「系统繁忙」。</p>
     */
    NOT_FOUND("EC-40401", 404, "请求的资源不存在"),
    /** 路径存在但方法不匹配（如把 GET 接口按 POST 调用），同属调用方问题。 */
    METHOD_NOT_ALLOWED("EC-40501", 405, "请求方法不被支持"),

    STATE_CONFLICT("EC-40902", 409, "当前状态不允许该操作"),
    WITHDRAW_EXCEEDED("EC-40903", 409, "撤回次数已用完"),
    EXPORT_NOT_READY("EC-40905", 409, "板块尚未全部通过，暂不能导出"),
    VERSION_CONFLICT("EC-40907", 409, "内容已被他人修改，请刷新后重试"),
    EXPORT_EXPIRED("EC-41001", 410, "下载链接已过期，请重新导出"),

    /** AI 生成次数超出当日配额：按账号计数，简历与现况总结合并计算。 */
    AI_QUOTA_EXCEEDED("EC-42901", 429, "今日 AI 生成次数已用完，请明天再试"),

    FIELD_VALIDATION_FAILED("EC-42201", 422, "字段校验未通过"),
    REQUIRED_FIELD_MISSING("EC-42202", 422, "必填内容未填写"),
    RETURN_REASON_TOO_SHORT("EC-42203", 422, "退回理由不少于 10 字"),
    /** 密码强度不足：长度 8–20 且至少包含三类字符。 */
    PASSWORD_WEAK("EC-42204", 422, "密码需包含大写字母、小写字母、数字、符号中的至少三类"),
    /** 改密时原密码不正确。用 422 而非 401，避免前端把它当作会话过期清登录态。 */
    PASSWORD_INCORRECT("EC-42206", 422, "原密码不正确"),
    IMPORT_TEMPLATE_INVALID("EC-42210", 422, "导入模板或文件格式不正确"),

    NOT_IMPLEMENTED("EC-50000", 501, "该功能尚未实现"),
    SYSTEM_ERROR("EC-50001", 500, "系统繁忙，请稍后重试"),
    STORAGE_UNAVAILABLE("EC-50002", 500, "文件服务暂不可用，请稍后重试"),
    EXPORT_GENERATE_FAILED("EC-50003", 500, "档案生成失败，请联系管理员"),

    /** AI 能力未启用或缺少密钥：属于部署配置问题，不是调用方错误。 */
    AI_DISABLED("EC-50301", 503, "AI 能力未启用或未配置，请联系管理员"),
    /** 外部模型服务不可用（超时、限流、上游 5xx）：可重试。 */
    AI_UNAVAILABLE("EC-50302", 503, "AI 服务暂不可用，请稍后重试"),
    /** 模型有响应但内容缺失/无法解析：重试通常可恢复。 */
    AI_RESPONSE_INVALID("EC-50201", 502, "AI 返回内容无法解析，请重试");

    private final String code;
    private final int httpStatus;
    private final String message;

    ResultCode(String code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getMessage() {
        return message;
    }
}
