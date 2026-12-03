package com.college.growth.life.controller;

import com.college.growth.common.profile.vo.PendingFieldVO;
import com.college.growth.common.result.Result;
import com.college.growth.life.common.LifeConstants;
import com.college.growth.life.dto.LifeReviewCorrectionDTO;
import com.college.growth.life.dto.LifeSectionSaveDTO;
import com.college.growth.life.service.LifeSectionService;
import com.college.growth.life.vo.LifeSectionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 板块四 生活心理（LIFE）接口入口。
 *
 * <p>路径与板块一至三完全一致（{@code /sections/life/{studentId}}），
 * 前端 {@code SectionShell} 按 {@code code} 复用同一套页面与请求封装：
 * 查详情 → 存草稿 → 提交 → 撤回。
 * 差异只在字段清单，字段由 {@code arc_field_def} 下发。</p>
 */
@RestController
@RequestMapping(LifeConstants.API_BASE_PATH)
public class LifeSectionController {

    private final LifeSectionService lifeSectionService;

    public LifeSectionController(LifeSectionService lifeSectionService) {
        this.lifeSectionService = lifeSectionService;
    }

    /** 查询板块详情：按 arc_field_def 渲染表单，逐字段计算可见与可编辑。 */
    @GetMapping("/{studentId}")
    public Result<LifeSectionVO> detail(@PathVariable Long studentId,
                                        @RequestParam(required = false) String academicYear) {
        return Result.success(lifeSectionService.detail(studentId, academicYear));
    }

    /** 保存草稿：逐字段校验后写入，DRAFT / RETURNED 之外的状态拒绝写入。 */
    @PutMapping("/{studentId}")
    public Result<Void> save(@PathVariable Long studentId,
                             @Valid @RequestBody LifeSectionSaveDTO dto) {
        lifeSectionService.save(studentId, dto);
        return Result.success();
    }

    /** 提交板块：校验必填齐全后由 DRAFT / RETURNED 转为 SUBMITTED。 */
    @PostMapping("/{studentId}/submit")
    public Result<Void> submit(@PathVariable Long studentId,
                               @RequestParam(required = false) String academicYear) {
        lifeSectionService.submit(studentId, academicYear);
        return Result.success();
    }

    /** 撤回提交：仅学生本人，全生命周期一次；第二次返回 EC-40903。 */
    @PostMapping("/{studentId}/withdraw")
    public Result<Void> withdraw(@PathVariable Long studentId,
                                 @RequestParam(required = false) String academicYear) {
        lifeSectionService.withdraw(studentId, academicYear);
        return Result.success();
    }

    /**
     * 审核期修正与认定：仅本班辅导员，板块须为 SUBMITTED。
     *
     * <p>只允许修正资助来源与资助认定结论；可选同时通过 / 退回。
     * 修正、认定、状态流转与日志同一事务，任一步失败全部回滚。</p>
     */
    @PostMapping("/{studentId}/review")
    public Result<LifeSectionVO> reviewCorrect(@PathVariable Long studentId,
                                               @Valid @RequestBody LifeReviewCorrectionDTO dto) {
        return Result.success(lifeSectionService.reviewCorrect(studentId, dto));
    }

    /**
     * 确认待确认值：仅该班现任辅导员。
     *
     * <p>重大事件备忘录等字段由学生提交修改申请后进入待确认区，
     * 辅导员确认后新值生效，板块才能通过审核。</p>
     */
    @PostMapping("/{studentId}/fields/{fieldCode}/confirm")
    public Result<PendingFieldVO> confirmField(@PathVariable Long studentId,
                                               @PathVariable String fieldCode,
                                               @RequestParam(required = false) String academicYear) {
        return Result.success(lifeSectionService.confirmField(studentId, fieldCode, academicYear));
    }

    /** 驳回待确认值：丢弃学生的修改申请，正式值保持不变。 */
    @PostMapping("/{studentId}/fields/{fieldCode}/reject")
    public Result<Void> rejectField(@PathVariable Long studentId,
                                    @PathVariable String fieldCode,
                                    @RequestParam(required = false) String academicYear) {
        lifeSectionService.rejectField(studentId, fieldCode, academicYear);
        return Result.success();
    }
}
