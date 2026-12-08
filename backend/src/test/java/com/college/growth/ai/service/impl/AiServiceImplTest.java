package com.college.growth.ai.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.college.growth.ai.client.AiClient;
import com.college.growth.ai.config.AiProperties;
import com.college.growth.ai.service.AiGuard;
import com.college.growth.ai.service.AiService;
import com.college.growth.ai.service.ResumeDataCollector;
import com.college.growth.ai.service.ResumeDocxRenderer;
import com.college.growth.ai.service.ResumeDocument;
import com.college.growth.ai.service.ResumeFacts;
import com.college.growth.ai.vo.AiResumeVO;
import com.college.growth.ai.vo.AiSummaryVO;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import com.college.growth.dashboard.service.DashboardService;
import com.college.growth.dashboard.vo.DashboardOverviewVO;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * AI 编排单测：权限、配额、缓存与「数字由后端算好再喂给模型」。
 *
 * <p>不连 Redis、不连模型：护栏与客户端都是 mock，验证的是调用顺序与拒绝条件。</p>
 */
@ExtendWith(MockitoExtension.class)
class AiServiceImplTest {

    private static final String YEAR = "2025-2026-1";

    private static final long STUDENT_ID = 1001L;

    @Mock
    private AiClient aiClient;

    @Mock
    private AiGuard guard;

    @Mock
    private ResumeDataCollector resumeDataCollector;

    @Mock
    private ResumeDocxRenderer docxRenderer;

    @Mock
    private DashboardService dashboardService;

    private AiProperties properties;

    private AiServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        service = new AiServiceImpl(properties, aiClient, guard, resumeDataCollector,
                docxRenderer, dashboardService);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("学生生成简历：采集本人档案、占用配额并写缓存")
    void resumeGeneratesForStudent() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));
        when(resumeDataCollector.collect(STUDENT_ID, YEAR)).thenReturn(facts());
        when(guard.digest(anyString())).thenReturn("cache-key");
        when(guard.cached("cache-key")).thenReturn(null);
        when(aiClient.complete(anyString(), anyString())).thenReturn("简历正文");

        AiResumeVO result = service.resume(YEAR);

        assertEquals(STUDENT_ID, result.getStudentId());
        assertEquals(YEAR, result.getAcademicYear());
        assertEquals("简历正文", result.getContent());
        verify(guard).acquire(STUDENT_ID);
        verify(guard).remember("cache-key", "简历正文");
    }

    @Test
    @DisplayName("命中缓存时不调用模型、不占配额")
    void resumeUsesCache() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));
        when(resumeDataCollector.collect(STUDENT_ID, YEAR)).thenReturn(facts());
        when(guard.digest(anyString())).thenReturn("cache-key");
        when(guard.cached("cache-key")).thenReturn("缓存内容");

        AiResumeVO result = service.resume(YEAR);

        assertEquals("缓存内容", result.getContent());
        assertTrue(result.isCached());
        verify(aiClient, never()).complete(anyString(), anyString());
        verify(guard, never()).acquire(anyLong());
    }

    @Test
    @DisplayName("导出简历 Word：复用缓存正文并生成 docx 文件名")
    void resumeDocxGeneratesFile() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));
        when(resumeDataCollector.collect(STUDENT_ID, YEAR)).thenReturn(facts());
        when(guard.digest(anyString())).thenReturn("docx-key");
        when(guard.cached("docx-key")).thenReturn("简历正文");
        when(docxRenderer.render(any(ResumeDocument.class))).thenReturn(new byte[]{1, 2, 3});

        AiService.ResumeDocx file = service.resumeDocx(YEAR);

        assertEquals("resume-2024010101.docx", file.fileName());
        assertEquals(3, file.bytes().length);
        verify(docxRenderer).render(any(ResumeDocument.class));
    }

    @Test
    @DisplayName("非学生不能生成简历")
    void resumeDeniedForStaff() {
        UserContext.set(new CurrentUser(9001L, UserRoleEnum.COU, false));

        BusinessException error = assertThrows(BusinessException.class, () -> service.resume(YEAR));

        assertEquals(ResultCode.PERMISSION_DENIED, error.getResultCode());
    }

    @Test
    @DisplayName("档案为空时提示先补档案，不调用模型")
    void resumeRejectsEmptyFacts() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));
        when(resumeDataCollector.collect(STUDENT_ID, YEAR))
                .thenReturn(new ResumeFacts(Map.of(), List.of()));

        BusinessException error = assertThrows(BusinessException.class, () -> service.resume(YEAR));

        assertEquals(ResultCode.PARAM_MISSING, error.getResultCode());
        verify(aiClient, never()).complete(anyString(), anyString());
    }

    @Test
    @DisplayName("辅导员生成总结：把看板聚合数字交给模型")
    void summaryGeneratesForCounselor() {
        UserContext.set(new CurrentUser(9001L, UserRoleEnum.COU, false));
        when(dashboardService.overview(YEAR, null)).thenReturn(overview());
        when(guard.digest(anyString())).thenReturn("summary-key");
        when(guard.cached("summary-key")).thenReturn(null);
        when(aiClient.complete(anyString(), contains("建档学生：40 人"))).thenReturn("总结正文");

        AiSummaryVO result = service.summary(YEAR, null);

        assertEquals("我的班级", result.getScopeLabel());
        assertEquals("总结正文", result.getContent());
        verify(dashboardService).overview(YEAR, null);
    }

    @Test
    @DisplayName("学生不能生成学院/班级总结")
    void summaryDeniedForStudent() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));

        BusinessException error = assertThrows(BusinessException.class, () -> service.summary(YEAR, null));

        assertEquals(ResultCode.PERMISSION_DENIED, error.getResultCode());
    }

    @Test
    @DisplayName("无临时授权的管理员不能生成总结")
    void summaryDeniedForAdminWithoutGrant() {
        UserContext.set(new CurrentUser(1L, UserRoleEnum.ADMIN, false));

        BusinessException error = assertThrows(BusinessException.class, () -> service.summary(YEAR, null));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, error.getResultCode());
    }

    @Test
    @DisplayName("AI 未配置时学生被拒，返回 EC-50301")
    void disabledRejectedForStudent() {
        properties.setEnabled(false);
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));

        BusinessException error = assertThrows(BusinessException.class, () -> service.resume(YEAR));

        assertEquals(ResultCode.AI_DISABLED, error.getResultCode());
    }

    private ResumeFacts facts() {
        return new ResumeFacts(Map.of("姓名", "李明", "学号", "2024010101"),
                List.of(new ResumeFacts.FactSection("学业发展", List.of("短期学业目标：考研"))));
    }

    private DashboardOverviewVO overview() {
        DashboardOverviewVO overview = new DashboardOverviewVO();
        overview.setAcademicYear(YEAR);
        overview.setScopeLabel("我的班级");
        overview.setStudentTotal(40);
        overview.setCompletedStudents(30);
        overview.setCompletionRate(new BigDecimal("75.0"));
        overview.setReturnedRate(new BigDecimal("2.5"));
        overview.setAverageReviewHours(BigDecimal.ZERO);
        return overview;
    }
}
