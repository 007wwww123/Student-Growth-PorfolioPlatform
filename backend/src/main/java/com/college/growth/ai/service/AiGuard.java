package com.college.growth.ai.service;

/**
 * AI 调用护栏：每日配额与结果缓存。
 *
 * <p>抽成接口是为了让业务层不直接依赖 Redis：单测可以换成内存实现，
 * 生产实现（{@link com.college.growth.ai.service.impl.RedisAiGuard}）在 Redis
 * 不可用时只降级、不阻断主流程。</p>
 */
public interface AiGuard {

    /**
     * 占用一次当日配额。
     *
     * @throws com.college.growth.common.exception.BusinessException 配额用尽（{@code EC-42901}）
     */
    void acquire(Long userId);

    /** 读取缓存正文；未命中或缓存不可用时返回 {@code null}。 */
    String cached(String key);

    /** 写入缓存正文；缓存不可用时静默跳过。 */
    void remember(String key, String content);

    /** 把提示词折叠成稳定缓存键（SHA-256），避免把长文本直接当 Redis key。 */
    String digest(String text);
}
