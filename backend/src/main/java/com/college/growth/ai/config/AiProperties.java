package com.college.growth.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AI 能力配置（前缀 {@code growth.ai}）。
 *
 * <p>{@code enabled} 默认关闭：没有配置密钥的环境（CI、新克隆的仓库）不应因为
 * 一个可选能力而启动失败，也不应悄悄把学生档案发往外部服务。只有环境变量
 * 同时给出 {@code AI_ENABLED=true} 与非空 {@code AI_API_KEY} 时才真正可用。</p>
 *
 * <p>密钥只走环境变量或本地 {@code application-local.yml}（已在 .gitignore），
 * 禁止写进 {@code application.yml} 默认值，也禁止下发给前端。</p>
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "growth.ai")
public class AiProperties {

    /** 是否启用 AI 能力；默认关闭。 */
    private boolean enabled = false;

    /** OpenAI 兼容端点，需以版本段结尾（如 {@code https://host/v1}）。 */
    private String baseUrl = "https://maas-api.simple-server.cn/v1";

    /** API Key，只从环境变量注入。 */
    private String apiKey = "";

    /** 模型标识，如 qwen3.8-flash / deepseek-v4.1-flash。 */
    private String model = "qwen3.8-flash";

    /** 单次调用读超时（秒）。外部服务慢时宁可失败，也不占着请求线程。 */
    private int timeoutSeconds = 30;

    /** 每个账号每天最多生成次数（简历与总结合计）。 */
    private int dailyLimit = 20;

    /** 发给模型的输入字符上限，防止异常数据把请求撑大。 */
    private int maxInputChars = 8000;

    /** 输出 token 上限。 */
    private int maxOutputTokens = 1200;

    /** 结果缓存时长（分钟）；数据变化会自然改变缓存键。 */
    private int cacheTtlMinutes = 360;

    /** 配置是否完整可调用。 */
    public boolean isAvailable() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }
}
