package com.college.growth.ai.client;

import com.college.growth.ai.config.AiProperties;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * OpenAI 兼容 Chat Completions 客户端。
 *
 * <p>只做一件事：把 system/user 两段提示词发给模型并取回正文。业务规则
 * （谁能生成、发哪些数据、限流缓存）都在 Service 层，客户端保持无状态、可替换。
 * 不使用流式响应：简历与总结都是一次性文本，流式只会让前端与超时处理复杂化。</p>
 *
 * <p>日志只记录状态码与截断后的错误体，禁止记录提示词与模型输出——提示词里是学生档案，
 * 输出里是完整简历，两者都不该进日志。</p>
 */
@Component
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    private static final int ERROR_BODY_LOG_LIMIT = 300;

    private final AiProperties properties;

    private final ObjectMapper objectMapper;

    private final RestClient restClient;

    public AiClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(Math.min(10, Math.max(1, properties.getTimeoutSeconds()))));
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(1, properties.getTimeoutSeconds())));
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(properties.getBaseUrl()))
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * 调用模型并返回正文。
     *
     * @throws BusinessException {@code EC-50301} 未启用/未配置；{@code EC-50302} 上游失败；
     *                           {@code EC-50201} 响应缺少正文
     */
    public String complete(String systemPrompt, String userPrompt) {
        requireAvailable();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        body.put("temperature", 0.3);
        body.put("max_tokens", properties.getMaxOutputTokens());
        body.put("stream", false);

        // 先序列化成字符串再发送：由 String 转换器显式写 Content-Length，
        // 既不依赖 Map 的流式输出，也让代理/网关更容易转发（部分网关不接 chunked）。
        String requestBody;
        try {
            requestBody = objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            log.warn("AI 请求体序列化失败: {}", ex.getMessage());
            throw new BusinessException(ResultCode.AI_UNAVAILABLE);
        }

        try {
            String response = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);
            return extractContent(response);
        } catch (BusinessException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            log.warn("AI 上游返回错误 status={} body={}", ex.getStatusCode(),
                    abbreviate(ex.getResponseBodyAsString()));
            throw new BusinessException(ResultCode.AI_UNAVAILABLE);
        } catch (Exception ex) {
            // 连接失败、读超时、DNS 解析失败都归入「暂不可用」：对调用方来说都是稍后重试
            log.warn("AI 调用异常: {}", ex.getMessage());
            throw new BusinessException(ResultCode.AI_UNAVAILABLE);
        }
    }

    /** 配置不完整时快速失败，避免拿空 Key 去请求上游。 */
    private void requireAvailable() {
        if (!properties.isEnabled()) {
            throw new BusinessException(ResultCode.AI_DISABLED, "AI 能力未启用，请联系管理员");
        }
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new BusinessException(ResultCode.AI_DISABLED, "AI 服务未配置 API Key，请联系管理员");
        }
    }

    /**
     * 从 OpenAI 兼容响应中取 {@code choices[0].message.content}。
     *
     * <p>上游偶尔会返回空 choices（内容审核拦截）或纯文本错误页，这两种都必须
     * 转成明确的业务码，不能把 {@code null} 一路传到前端变成空白简历。</p>
     */
    String extractContent(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID, "AI 返回内容为空，请重试");
        }
        JsonNode content;
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            content = root.path("choices").path(0).path("message").path("content");
        } catch (Exception ex) {
            log.warn("AI 响应无法解析: {}", ex.getMessage());
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID);
        }
        if (content.isMissingNode() || content.isNull() || content.asText().isBlank()) {
            throw new BusinessException(ResultCode.AI_RESPONSE_INVALID, "AI 未返回有效内容，请重试");
        }
        return content.asText().trim();
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String value = text.replace('\n', ' ').trim();
        return value.length() <= ERROR_BODY_LOG_LIMIT ? value : value.substring(0, ERROR_BODY_LOG_LIMIT) + "…";
    }

    private String trimTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
