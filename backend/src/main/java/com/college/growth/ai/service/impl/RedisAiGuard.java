package com.college.growth.ai.service.impl;

import com.college.growth.ai.config.AiProperties;
import com.college.growth.ai.service.AiGuard;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 实现的 AI 护栏。
 *
 * <p>配额按「账号 + 自然日（Asia/Shanghai）」计数，简历与总结合并计算；
 * 过期时间设两天，跨天时旧键自然淘汰，不需要定时任务清理。</p>
 *
 * <p>缓存键是提示词的 SHA-256：学生档案或统计数字变化后提示词随之变化，
 * 旧缓存不会再命中，因此不需要做主动失效。</p>
 *
 * <p><b>Redis 故障一律降级放行</b>：配额与缓存都不是业务正确性的前提，
 * 为了它们让「看板看不了、简历生成不了」是本末倒置。降级只记一条 WARN。</p>
 */
@Component
public class RedisAiGuard implements AiGuard {

    private static final Logger log = LoggerFactory.getLogger(RedisAiGuard.class);

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final String QUOTA_PREFIX = "growth:ai:quota:";

    private static final String CACHE_PREFIX = "growth:ai:cache:";

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final StringRedisTemplate redis;

    private final AiProperties properties;

    public RedisAiGuard(StringRedisTemplate redis, AiProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    @Override
    public void acquire(Long userId) {
        if (userId == null || userId <= 0) {
            return;
        }
        String key = QUOTA_PREFIX + userId + ":" + LocalDate.now(ZONE).format(DAY);
        try {
            Long used = redis.opsForValue().increment(key);
            if (used != null && used == 1L) {
                redis.expire(key, Duration.ofDays(2));
            }
            if (used != null && used > properties.getDailyLimit()) {
                throw new BusinessException(ResultCode.AI_QUOTA_EXCEEDED,
                        "今日 AI 生成次数已用完（" + properties.getDailyLimit() + " 次/天），请明天再试");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (DataAccessException ex) {
            log.warn("AI 配额计数失败，已降级放行: {}", ex.getMessage());
        }
    }

    @Override
    public String cached(String key) {
        try {
            return redis.opsForValue().get(CACHE_PREFIX + key);
        } catch (DataAccessException ex) {
            log.warn("AI 缓存读取失败，已跳过缓存: {}", ex.getMessage());
            return null;
        }
    }

    @Override
    public void remember(String key, String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        try {
            redis.opsForValue().set(CACHE_PREFIX + key, content,
                    Duration.ofMinutes(Math.max(1, properties.getCacheTtlMinutes())));
        } catch (DataAccessException ex) {
            log.warn("AI 缓存写入失败，已忽略: {}", ex.getMessage());
        }
    }

    @Override
    public String digest(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16));
                hex.append(Character.forDigit(value & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception ex) {
            // SHA-256 是 JDK 必备算法，走到这里说明运行环境异常；用长度+哈希码兜底，只影响命中率
            return "fallback-" + Integer.toHexString(String.valueOf(text).hashCode());
        }
    }
}
