package com.college.growth.ai.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.college.growth.ai.config.AiProperties;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 客户端响应解析与配置校验：不触网，只验证失败路径给出明确业务码。 */
class AiClientTest {

    @Test
    @DisplayName("未启用时快速失败，返回 EC-50301，不发起请求")
    void disabledFailsFast() {
        AiClient client = new AiClient(new AiProperties(), new ObjectMapper());

        BusinessException error = assertThrows(BusinessException.class,
                () -> client.complete("system", "user"));

        assertEquals(ResultCode.AI_DISABLED, error.getResultCode());
    }

    @Test
    @DisplayName("启用但没配 Key 同样按未配置处理")
    void blankKeyFailsFast() {
        AiProperties properties = new AiProperties();
        properties.setEnabled(true);
        AiClient client = new AiClient(properties, new ObjectMapper());

        BusinessException error = assertThrows(BusinessException.class,
                () -> client.complete("system", "user"));

        assertEquals(ResultCode.AI_DISABLED, error.getResultCode());
    }

    @Test
    @DisplayName("正常响应取 choices[0].message.content 并去掉首尾空白")
    void extractsContent() {
        AiClient client = new AiClient(enabledProperties(), new ObjectMapper());

        String content = client.extractContent(
                "{\"choices\":[{\"message\":{\"content\":\"  简历正文  \"}}]}");

        assertEquals("简历正文", content);
    }

    @Test
    @DisplayName("缺少 choices 或正文为空时返回 EC-50201")
    void rejectsMissingContent() {
        AiClient client = new AiClient(enabledProperties(), new ObjectMapper());

        assertThrows(BusinessException.class, () -> client.extractContent("{\"choices\":[]}"));
        assertThrows(BusinessException.class, () -> client.extractContent("{\"choices\":null}"));
    }

    @Test
    @DisplayName("非 JSON 响应返回 EC-50201 而不是 500")
    void rejectsNonJson() {
        AiClient client = new AiClient(enabledProperties(), new ObjectMapper());

        BusinessException error = assertThrows(BusinessException.class,
                () -> client.extractContent("<html>bad gateway</html>"));

        assertEquals(ResultCode.AI_RESPONSE_INVALID, error.getResultCode());
    }

    private AiProperties enabledProperties() {
        AiProperties properties = new AiProperties();
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        return properties;
    }
}
