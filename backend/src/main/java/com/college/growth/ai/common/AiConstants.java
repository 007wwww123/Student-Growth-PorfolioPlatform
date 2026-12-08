package com.college.growth.ai.common;

/**
 * AI 能力公共常量。
 *
 * <p>接口路径单独抽常量，既避免 Controller 与契约各写一遍，
 * 也让 {@code scripts/check-api-drift.py} 能解析出真实前缀。</p>
 */
public final class AiConstants {

    /** AI 接口统一前缀，挂在 {@code /api} 之下。 */
    public static final String API_BASE_PATH = "/ai";

    private AiConstants() {
    }
}
