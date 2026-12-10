package com.college.growth.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.TimeZone;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JSON 序列化配置。
 *
 * <p>时间统一使用东八区；日期与日期时间以字符串输出，避免前端拿到时间戳后再做时区换算。
 * 响应体中的 {@code timestamp} 字段为带偏移量的 ISO-8601 格式。</p>
 *
 * <p>整数按「能否被浏览器精确表示」决定输出类型：见 {@link SafeLongSerializer}。</p>
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfig {

    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final String DATE_PATTERN = "yyyy-MM-dd";

    /**
     * JavaScript 能精确表示的最大整数（2^53 - 1）。
     *
     * <p>超过它的整数经 {@code JSON.parse} 会丢低位，且不报错。</p>
     */
    static final long JS_MAX_SAFE_INTEGER = 9007199254740991L;

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jacksonCustomizer() {
        DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern(DATE_PATTERN);
        return builder -> builder
                .timeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .serializers(new LocalDateTimeSerializer(dateTimeFormatter))
                .serializers(new LocalDateSerializer(dateFormatter))
                .deserializers(new LocalDateTimeDeserializer(dateTimeFormatter))
                .deserializers(new LocalDateDeserializer(dateFormatter))
                .serializerByType(Long.class, new SafeLongSerializer())
                .serializerByType(Long.TYPE, new SafeLongSerializer());
    }

    /**
     * 超出 JS 安全整数范围的 {@link Long} 以字符串输出，其余仍是数字。
     *
     * <p><b>为什么需要它：</b>业务表主键是雪花 ID（19 位，约 2^60）。前端 {@code JSON.parse}
     * 把 JSON 数字读成双精度浮点，超过 2^53 时静默取整——例如 {@code 2131022335863885825}
     * 到浏览器变成 {@code 2131022335863885800}。前端再把这个 ID 拼进
     * {@code /sections/basic/{studentId}}，服务端就按一个不存在的学生判定数据范围，
     * 辅导员看到的是「无权访问该学生的档案」（EC-40302），而不是学生不存在或参数错误。
     * 这类缺陷不会在日志里留下「精度丢失」的痕迹，只能从路径参数与库里 ID 的差值看出来。</p>
     *
     * <p><b>为什么不是全部 Long 都转字符串：</b>{@code total}、{@code pageSize}、耗时、
     * 时间戳秒数都在安全范围内，前端按数字使用（比较大小、算分页）的地方很多；
     * 全部转字符串会把这些地方改成隐式字符串运算。因此按<b>数值</b>而不是按字段名判断：
     * 只有真正超出安全范围的值才转字符串，接口对前端保持「小整数是数字、雪花 ID 是字符串」。</p>
     *
     * <p>反序列化方向（客户端把字符串 ID 传回服务端，例如解冻申请体的 {@code studentId}）
     * 由 Jackson 默认的数字字符串转换承担，本类不做改动。</p>
     */
    static final class SafeLongSerializer extends JsonSerializer<Long> {

        @Override
        public void serialize(Long value, JsonGenerator gen, SerializerProvider serializers)
                throws IOException {
            if (value == null) {
                gen.writeNull();
            } else if (value > JS_MAX_SAFE_INTEGER || value < -JS_MAX_SAFE_INTEGER) {
                gen.writeString(value.toString());
            } else {
                gen.writeNumber(value);
            }
        }
    }
}
