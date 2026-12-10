package com.college.growth.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * 雪花 ID 序列化单测。
 *
 * <p>背景：主键是 19 位雪花 ID，浏览器 {@code JSON.parse} 只能精确表示 2^53 以内的整数，
 * 超出的 ID 会被静默取整，前端据此拼出的路径参数指向不存在的学生，
 * 辅导员看到的是「无权访问该学生的档案」。因此接口必须把这类整数输出为字符串。</p>
 *
 * <p>同时锁住反向约束：分页总数等小整数仍是数字，不能被一并字符串化，
 * 否则前端所有按数字使用的地方（比较、分页计算）都会失效。</p>
 */
class SafeLongSerializerTest {

    /** 库里真实出现过的一条学生 ID，超出 2^53。 */
    private static final long SNOWFLAKE_ID = 2131022335863885825L;

    private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        new JacksonConfig().jacksonCustomizer().customize(builder);
        mapper = builder.build();
    }

    @Test
    @DisplayName("超出 2^53 的 Long（含基本类型 long）输出为字符串")
    void snowflakeIdAsString() throws Exception {
        String json = mapper.writeValueAsString(new Payload(SNOWFLAKE_ID, SNOWFLAKE_ID));

        assertTrue(json.contains("\"bigId\":\"" + SNOWFLAKE_ID + "\""), json);
        assertTrue(json.contains("\"primitiveId\":\"" + SNOWFLAKE_ID + "\""), json);
    }

    @Test
    @DisplayName("安全范围内的整数（分页总数、小 ID）仍输出为数字")
    void smallLongStaysNumber() throws Exception {
        String json = mapper.writeValueAsString(new Payload(0L, 0L));

        assertTrue(json.contains("\"bigId\":0"), json);
        assertTrue(json.contains("\"primitiveId\":0"), json);
    }

    @Test
    @DisplayName("边界值：2^53-1 仍是数字，2^53 起转字符串")
    void boundary() throws Exception {
        String atLimit = mapper.writeValueAsString(new Payload(JacksonConfig.JS_MAX_SAFE_INTEGER, 0L));
        String overLimit = mapper.writeValueAsString(
                new Payload(JacksonConfig.JS_MAX_SAFE_INTEGER + 1, 0L));

        assertTrue(atLimit.contains("\"bigId\":" + JacksonConfig.JS_MAX_SAFE_INTEGER), atLimit);
        assertTrue(overLimit.contains(
                "\"bigId\":\"" + (JacksonConfig.JS_MAX_SAFE_INTEGER + 1) + "\""), overLimit);
    }

    @Test
    @DisplayName("字段值为 null 时仍输出 JSON null，不变成字符串 \"null\"")
    void nullStaysNull() throws Exception {
        assertEquals("{\"bigId\":null}", mapper.writeValueAsString(new NullablePayload(null)));
    }

    @Test
    @DisplayName("客户端把字符串 ID 传回来时仍能绑定为 Long")
    void stringIdDeserializesBackToLong() throws Exception {
        Payload payload = mapper.readValue(
                "{\"bigId\":\"" + SNOWFLAKE_ID + "\",\"primitiveId\":\"" + SNOWFLAKE_ID + "\"}",
                Payload.class);

        assertEquals(Long.valueOf(SNOWFLAKE_ID), payload.bigId());
        assertEquals(SNOWFLAKE_ID, payload.primitiveId());
    }

    /** 同时覆盖包装类型与基本类型，两者都要走同一条规则。 */
    record Payload(Long bigId, long primitiveId) {
    }

    /** 空值分支。 */
    record NullablePayload(Long bigId) {
    }
}
