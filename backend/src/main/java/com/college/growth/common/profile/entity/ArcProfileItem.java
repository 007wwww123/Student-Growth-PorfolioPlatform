package com.college.growth.common.profile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 字段值（物理表 {@code arc_profile_item}）：一行一个字段。
 *
 * <p>用 EAV 变体而非「一板块一张宽表」，是因为六板块共 48 个主表字段且会随政策增删，
 * 宽表意味着每次加字段都要改表结构与实体；这里加字段只加一行定义。</p>
 *
 * <p>STU_CFM 字段的修改先写 {@code pendingText/pendingJson}，{@code confirmStatus=PENDING}，
 * 辅导员确认后才替换正式值。</p>
 */
@Data
@TableName("arc_profile_item")
public class ArcProfileItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属板块实例。 */
    private Long profileId;

    /** 字段编码，如 basic.phone。 */
    private String fieldCode;

    /** 文本类字段值。 */
    private String valueText;

    /** JSON 类字段值。 */
    private String valueJson;

    /** 待确认文本值。 */
    private String pendingText;

    /** 待确认 JSON 值。 */
    private String pendingJson;

    /** NONE / PENDING / APPROVED / REJECTED。 */
    private String confirmStatus;

    private Long confirmedBy;

    private LocalDateTime confirmedAt;

    private Long updatedBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /**
     * 是否存在待确认值。
     *
     * <p>必须同时满足「状态为待确认」和「候选值列非空」：历史实现里有一批记录只把
     * {@code confirm_status} 置成 PENDING、两个候选值列却是 SQL NULL，既展示不出
     * 「改成什么」，确认与驳回也都会因为缺少候选值失败（EC-40902），
     * 学生端因此长期挂着一个点不动的「待确认修改」。候选列全是 NULL 时按「没有待确认值」处理，
     * 与 {@code PendingFieldService} 的判定保持一致。</p>
     *
     * <p>「清空字段」是合法的待确认值，写入时记为 JSON 字符串 {@code null}（非 SQL NULL），
     * 因此不会被这里误判。</p>
     */
    public boolean hasPending() {
        return "PENDING".equals(confirmStatus) && (pendingText != null || pendingJson != null);
    }
}
