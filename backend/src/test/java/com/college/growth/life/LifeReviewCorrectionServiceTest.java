package com.college.growth.life;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.field.validation.FieldValidatorRegistry;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.log.service.ChangeLogService;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.service.PendingFieldService;
import com.college.growth.common.profile.service.ProfileCompletenessService;
import com.college.growth.common.profile.service.ProfileItemService;
import com.college.growth.common.profile.service.ProfileLocator;
import com.college.growth.common.profile.service.SectionFormService;
import com.college.growth.common.profile.service.SectionFormView;
import com.college.growth.common.result.ResultCode;
import com.college.growth.life.dto.LifeReviewCorrectionDTO;
import com.college.growth.life.service.impl.LifeSectionServiceImpl;
import com.college.growth.review.service.ProfileWorkflowService;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 审核期修正与认定的权限、白名单、留痕与事务边界。
 *
 * <p>事务回滚由 Spring {@code @Transactional} 保证，这里验证「修正与审核结论在同一方法内、
 * 校验失败时不会先调用审核」这一关键顺序；字段值写入与日志在同一事务中，失败会整体回滚。</p>
 */
@ExtendWith(MockitoExtension.class)
class LifeReviewCorrectionServiceTest {

    private static final Long STUDENT_ID = 1001L;

    private static final Long COUNSELOR_ID = 9001L;

    private static final String YEAR = "2025-2026-1";

    @Mock
    private SectionFormService forms;

    @Mock
    private ProfileLocator locator;

    @Mock
    private ProfileItemService itemService;

    @Mock
    private ProfileCompletenessService completeness;

    @Mock
    private ChangeLogService history;

    @Mock
    private FieldDefService definitions;

    @Mock
    private FieldValidatorRegistry validators;

    @Mock
    private StudentClassService classes;

    @Mock
    private ProfileWorkflowService workflow;

    @Mock
    private AuditLogService audit;

    @Mock
    private PendingFieldService pendingFieldService;

    private LifeSectionServiceImpl service;

    private ArcProfile profile;

    @BeforeEach
    void setUp() {
        service = new LifeSectionServiceImpl(forms, locator, itemService, completeness, history,
                definitions, validators, classes, workflow, audit, pendingFieldService);
        profile = new ArcProfile();
        profile.setId(3001L);
        profile.setStudentId(STUDENT_ID);
        profile.setSectionCode("LIFE");
        profile.setAcademicYear(YEAR);
        profile.setStatus(ProfileStatusEnum.SUBMITTED.name());

        lenient().when(locator.find(STUDENT_ID, "LIFE", YEAR)).thenReturn(profile);
        lenient().when(classes.isCounselorOf(STUDENT_ID, YEAR, COUNSELOR_ID)).thenReturn(true);
        lenient().when(definitions.listActive("LIFE")).thenReturn(List.of(aidSourceDef(), aidNeedDef()));
        lenient().when(itemService.loadByProfile(3001L)).thenReturn(new LinkedHashMap<>());
        lenient().when(validators.validate(any(), any())).thenReturn(Optional.empty());
        lenient().when(forms.detail(STUDENT_ID, YEAR,
                        com.college.growth.common.enums.SectionCodeEnum.LIFE))
                .thenReturn(new SectionFormView("SUBMITTED", Map.of(), false, List.of()));
        lenient().when(completeness.compute(profile)).thenReturn(BigDecimal.ZERO);
        UserContext.set(new CurrentUser(COUNSELOR_ID, UserRoleEnum.COU, false));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void counselorCanCorrectBothFieldsAndApproveInOneCall() {
        LifeReviewCorrectionDTO dto = new LifeReviewCorrectionDTO();
        dto.setAcademicYear(YEAR);
        dto.setFields(Map.of("aidSource", List.of("助学贷款"), "aidNeed", "NEED"));
        dto.setDecision("APPROVE");

        service.reviewCorrect(STUDENT_ID, dto);

        verify(itemService, times(2)).save(any());
        verify(workflow).approve(profile, null);
        verify(history).record(eq(profile), eq(ChangeLogService.BIZ_REVIEW), eq("life.aidSource"),
                isNull(), eq("助学贷款"), isNull(), isNull(), eq("辅导员审核修正"));
        verify(history).record(eq(profile), eq(ChangeLogService.BIZ_REVIEW), eq("life.aidNeed"),
                isNull(), eq("NEED"), isNull(), isNull(), eq("辅导员审核修正"));
        verify(audit, times(2)).record(eq(AuditLogService.BIZ_REVIEW),
                eq(AuditLogService.TARGET_PROFILE), eq(3001L), eq(STUDENT_ID), eq("LIFE"),
                any(), eq(AuditLogService.ACTION_CORRECT), any());
    }

    @Test
    void studentCannotUseReviewCorrection() {
        UserContext.set(new CurrentUser(STUDENT_ID, UserRoleEnum.STU, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reviewCorrect(STUDENT_ID, correction(Map.of("aidNeed", "NEED"))));
        assertEquals(ResultCode.DATA_SCOPE_DENIED.getCode(), ex.getResultCode().getCode());
        verifyNoInteractions(workflow);
    }

    @Test
    void otherClassCounselorCannotCorrect() {
        when(classes.isCounselorOf(STUDENT_ID, YEAR, COUNSELOR_ID)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reviewCorrect(STUDENT_ID, correction(Map.of("aidNeed", "NEED"))));
        assertEquals(ResultCode.DATA_SCOPE_DENIED.getCode(), ex.getResultCode().getCode());
        verifyNoInteractions(workflow);
    }

    @Test
    void onlySubmittedProfilesCanBeCorrected() {
        profile.setStatus(ProfileStatusEnum.APPROVED.name());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reviewCorrect(STUDENT_ID, correction(Map.of("aidNeed", "NEED"))));
        assertEquals(ResultCode.STATE_CONFLICT.getCode(), ex.getResultCode().getCode());
        verifyNoInteractions(workflow);
    }

    @Test
    void fieldsOutsideWhitelistAreRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reviewCorrect(STUDENT_ID,
                        correction(Map.of("stressScore", "8"))));
        assertEquals(ResultCode.FIELD_NOT_EDITABLE.getCode(), ex.getResultCode().getCode());
        verifyNoInteractions(workflow);
    }

    @Test
    void invalidAidNeedFailsBeforeReviewDecision() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.reviewCorrect(STUDENT_ID,
                        correction(Map.of("aidNeed", "UNKNOWN"))));
        assertEquals(ResultCode.FIELD_VALIDATION_FAILED.getCode(), ex.getResultCode().getCode());
        verify(workflow, never()).approve(any(), any());
        verify(workflow, never()).reject(any(), any());
    }

    private LifeReviewCorrectionDTO correction(Map<String, Object> fields) {
        LifeReviewCorrectionDTO dto = new LifeReviewCorrectionDTO();
        dto.setAcademicYear(YEAR);
        dto.setFields(fields);
        return dto;
    }

    private ArcFieldDef aidSourceDef() {
        ArcFieldDef def = new ArcFieldDef();
        def.setId(1407L);
        def.setSectionCode("LIFE");
        def.setFieldCode("life.aidSource");
        def.setFieldName("资助来源");
        def.setFieldType("MULTI_SELECT");
        def.setValidator("STRING_LIST");
        def.setStatus(1);
        return def;
    }

    private ArcFieldDef aidNeedDef() {
        ArcFieldDef def = new ArcFieldDef();
        def.setId(1413L);
        def.setSectionCode("LIFE");
        def.setFieldCode("life.aidNeed");
        def.setFieldName("资助认定结论");
        def.setFieldType("SELECT");
        def.setValidator("ENUM");
        def.setStatus(1);
        return def;
    }
}
