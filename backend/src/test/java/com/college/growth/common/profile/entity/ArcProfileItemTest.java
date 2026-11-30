package com.college.growth.common.profile.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 待确认判定单测。
 *
 * <p>「有待确认值」必须同时满足状态为 PENDING、候选值列非空。历史数据里存在
 * 只有状态没有候选值的记录，若仍算作待确认，学生端会一直显示一条改不了也确认不了的提示。</p>
 */
class ArcProfileItemTest {

    @Test
    @DisplayName("状态 PENDING 且有候选文本才算待确认")
    void pendingWithTextCounts() {
        ArcProfileItem item = new ArcProfileItem();
        item.setConfirmStatus("PENDING");
        item.setPendingText("13900139000");
        assertTrue(item.hasPending());
    }

    @Test
    @DisplayName("状态 PENDING 且候选 JSON 为字符串 null（显式清空）也算待确认")
    void pendingWithExplicitClearCounts() {
        ArcProfileItem item = new ArcProfileItem();
        item.setConfirmStatus("PENDING");
        item.setPendingJson("null");
        assertTrue(item.hasPending());
    }

    @Test
    @DisplayName("状态 PENDING 但两个候选列都为空：按「没有待确认值」处理")
    void pendingWithoutCandidateDoesNotCount() {
        ArcProfileItem item = new ArcProfileItem();
        item.setConfirmStatus("PENDING");
        assertFalse(item.hasPending());
    }

    @Test
    @DisplayName("非 PENDING 状态即使残留候选值也不算待确认")
    void approvedWithLeftoverCandidateDoesNotCount() {
        ArcProfileItem item = new ArcProfileItem();
        item.setConfirmStatus("APPROVED");
        item.setPendingText("13900139000");
        assertFalse(item.hasPending());
    }
}
