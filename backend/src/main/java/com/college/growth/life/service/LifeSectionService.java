package com.college.growth.life.service;

import com.college.growth.common.profile.vo.PendingFieldVO;
import com.college.growth.life.dto.LifeReviewCorrectionDTO;
import com.college.growth.life.dto.LifeSectionSaveDTO;
import com.college.growth.life.vo.LifeSectionVO;

/**
 * 板块四 生活心理（LIFE）业务接口。
 *
 * <p>其他板块只能通过本接口访问 生活心理 的数据，禁止直接操作其数据表。</p>
 */
public interface LifeSectionService {

    /**
     * 查询指定学生某学年的板块详情。
     *
     * @param studentId    学生 ID
     * @param academicYear 学年，如 2025-2026-1；为空时取当前学年
     * @return 板块详情（含字段权限位、完成度与审核痕迹）
     */
    LifeSectionVO detail(Long studentId, String academicYear);

    /**
     * 保存草稿。
     *
     * @param studentId 学生 ID
     * @param dto       待保存的字段值
     */
    void save(Long studentId, LifeSectionSaveDTO dto);

    /**
     * 提交板块。
     *
     * @param studentId    学生 ID
     * @param academicYear 学年
     */
    void submit(Long studentId, String academicYear);

    /**
     * 撤回提交：仅学生本人，SUBMITTED 转 DRAFT，全生命周期一次。
     *
     * @param studentId    学生 ID
     * @param academicYear 学年
     */
    void withdraw(Long studentId, String academicYear);

    /**
     * 审核期修正与认定：仅本班辅导员，板块必须处于 SUBMITTED。
     *
     * <p>只允许修正资助来源与资助认定结论；可同时给出通过 / 退回结论。
     * 修正、认定、状态流转与日志在同一事务中完成。</p>
     *
     * @param studentId 学生 ID
     * @param dto       修正字段与审核结论
     * @return 修正后的板块详情
     */
    LifeSectionVO reviewCorrect(Long studentId, LifeReviewCorrectionDTO dto);

    /**
     * 确认待确认值：仅该班现任辅导员，新值自此生效。
     *
     * <p>用于重大事件备忘录等 STU_CFM 字段的学生修改申请。</p>
     */
    PendingFieldVO confirmField(Long studentId, String fieldCode, String academicYear);

    /** 驳回待确认值：丢弃学生的修改申请，正式值保持不变。 */
    void rejectField(Long studentId, String fieldCode, String academicYear);
}
