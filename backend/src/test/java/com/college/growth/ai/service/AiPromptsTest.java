package com.college.growth.ai.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.college.growth.dashboard.vo.ClassProgressVO;
import com.college.growth.dashboard.vo.DashboardOverviewVO;
import com.college.growth.dashboard.vo.SectionProgressVO;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 提示词单测：只断言「必须出现」与「绝不能出现」的内容。
 *
 * <p>这些断言是合规底线：模型不得被要求编造、统计数字必须原样传入、
 * 简历提示词必须显式禁止输出联系方式。</p>
 */
class AiPromptsTest {

    @Test
    @DisplayName("简历提示词带上档案事实，并要求不编造、不外发联系方式")
    void resumePromptCarriesFactsAndGuards() {
        ResumeFacts facts = new ResumeFacts(
                Map.of("姓名", "李明", "学号", "2024010101"),
                List.of(new ResumeFacts.FactSection("学业发展", List.of("短期学业目标：考研"))));

        AiPrompts.Prompt prompt = AiPrompts.resume(facts);

        assertTrue(prompt.system().contains("不得编造"));
        assertTrue(prompt.system().contains("身份证号"));
        assertTrue(prompt.system().contains("基本信息"));
        assertTrue(prompt.system().contains("教育背景"));
        assertTrue(prompt.system().contains("实习经历"));
        assertTrue(prompt.system().contains("校园经历"));
        assertTrue(prompt.system().contains("技能证书"));
        assertTrue(prompt.system().contains("自我评价"));
        assertTrue(prompt.system().contains("两个全角空格"));
        assertTrue(prompt.user().contains("姓名：李明"));
        assertTrue(prompt.user().contains("【学业发展】"));
        assertTrue(prompt.user().contains("短期学业目标：考研"));
    }

    @Test
    @DisplayName("总结提示词只带聚合数字，样本为 0 时标注暂无数据")
    void summaryPromptCarriesAggregatesOnly() {
        AiPrompts.Prompt prompt = AiPrompts.summary(overview());

        assertTrue(prompt.system().contains("只能引用"));
        assertTrue(prompt.user().contains("建档学生：40 人"));
        assertTrue(prompt.user().contains("完成率 75.0%"));
        assertTrue(prompt.user().contains("平均审核时长：暂无数据（样本 0 份）"));
        assertTrue(prompt.user().contains("软件2401"));
        // 名单与个人信息不应进入总结提示词
        assertFalse(prompt.user().contains("学号"));
        assertFalse(prompt.user().contains("身份证"));
    }

    private DashboardOverviewVO overview() {
        DashboardOverviewVO overview = new DashboardOverviewVO();
        overview.setAcademicYear("2025-2026-1");
        overview.setScopeLabel("我的班级");
        overview.setStudentTotal(40);
        overview.setCompletedStudents(30);
        overview.setCompletionRate(new BigDecimal("75.0"));
        overview.setPendingReview(2);
        overview.setReturnedProfiles(1);
        overview.setReturnedRate(new BigDecimal("2.5"));
        overview.setDraftProfiles(7);
        overview.setReviewedProfiles(0);
        overview.setAverageReviewHours(BigDecimal.ZERO);

        SectionProgressVO section = new SectionProgressVO();
        section.setSectionCode("basic");
        section.setSectionName("基本信息");
        section.setStudentCount(40);
        section.setApproved(30);
        section.setSubmitted(2);
        section.setReturned(1);
        section.setDraft(7);
        section.setCompletionRate(new BigDecimal("75.0"));
        overview.setSections(List.of(section));

        ClassProgressVO classRow = new ClassProgressVO();
        classRow.setClassName("软件2401");
        classRow.setStudentTotal(40);
        classRow.setCompletedStudents(30);
        classRow.setPendingReview(2);
        classRow.setCompletionRate(new BigDecimal("75.0"));
        classRow.setReturnedRate(new BigDecimal("2.5"));
        classRow.setReviewedProfiles(0);
        classRow.setAverageReviewHours(BigDecimal.ZERO);
        overview.setClasses(List.of(classRow));
        return overview;
    }
}
