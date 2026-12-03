package com.college.growth.life.dto;

import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

/**
 * 辅导员审核生活心理板块时的「修正 + 认定」入参。
 *
 * <p>与普通保存的关键差别：只允许修正 {@code aidSource}（资助来源）与
 * {@code aidNeed}（是否需资助）两个字段，并且只在板块处于「已提交」待审状态时可用。
 * 普通保存入口在 SUBMITTED 状态下会拒绝写入，因此这里单独开一条审核期通道，
 * 避免为了让辅导员能改一个字段而把「已提交内容不可改」的规则整体放开。</p>
 *
 * <p>{@code decision} 为空表示只保存修正；为 {@code APPROVE / REJECT} 时，
 * 修正、认定、审核状态流转和日志会在同一个事务中完成，任一步失败全部回滚。</p>
 */
@Data
public class LifeReviewCorrectionDTO {

    /** 学年，如 2025-2026-1；为空取当前学年。 */
    @Size(max = 16, message = "学年长度不能超过 16")
    private String academicYear;

    /**
     * 待修正字段：只接受 {@code aidSource} 与 {@code aidNeed}。
     *
     * <p>使用 Map 而不是固定属性，是为了区分「未提交该字段」与「显式提交 null 清空」。</p>
     */
    private Map<String, Object> fields = new LinkedHashMap<>();

    /** 审核结论：APPROVE / REJECT；为空表示只保存修正、不改变审核状态。 */
    private String decision;

    /** 审核意见，通过时可空。 */
    @Size(max = 255, message = "审核意见不能超过 255 字")
    private String comment;

    /** 退回理由，退回时必填且不少于 10 字。 */
    @Size(max = 255, message = "退回理由不能超过 255 字")
    private String reason;
}
