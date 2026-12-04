package com.college.growth.ai.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.college.growth.ai.config.AiProperties;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** Redis 护栏单测：配额边界、缓存降级与哈希稳定性。 */
@ExtendWith(MockitoExtension.class)
class RedisAiGuardTest {

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private AiProperties properties;

    private RedisAiGuard guard;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.setDailyLimit(2);
        properties.setCacheTtlMinutes(60);
        guard = new RedisAiGuard(redis, properties);
        lenient().when(redis.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    @DisplayName("提示词哈希稳定且为 64 位十六进制")
    void digestIsStable() {
        String first = guard.digest("同样的提示词");

        assertEquals(first, guard.digest("同样的提示词"));
        assertTrue(first.matches("[0-9a-f]{64}"));
    }

    @Test
    @DisplayName("超过每日上限抛 EC-42901，首次计数设置过期时间")
    void quotaExceeded() {
        when(valueOperations.increment(anyString())).thenReturn(1L, 2L, 3L);

        guard.acquire(1L);
        guard.acquire(1L);
        BusinessException error = assertThrows(BusinessException.class, () -> guard.acquire(1L));

        assertEquals(ResultCode.AI_QUOTA_EXCEEDED, error.getResultCode());
        verify(redis).expire(anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("Redis 故障时配额放行、缓存降级为未命中")
    void redisFailureDegrades() {
        when(valueOperations.increment(anyString()))
                .thenThrow(new RedisConnectionFailureException("redis down"));
        when(valueOperations.get(anyString()))
                .thenThrow(new RedisConnectionFailureException("redis down"));

        assertDoesNotThrow(() -> guard.acquire(1L));
        assertNull(guard.cached("key"));
        assertDoesNotThrow(() -> guard.remember("key", "content"));
    }
}
