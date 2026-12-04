package com.college.growth.export.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.college.growth.academic.record.mapper.ArcCertificateMapper;
import com.college.growth.academic.record.mapper.ArcEventMapper;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.mapper.ArcFieldDefMapper;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.mapper.ArcProfileItemMapper;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.export.entity.SysExportTask;
import com.college.growth.export.mapper.SysExportTaskMapper;
import com.college.growth.export.service.impl.ProfileExportServiceImpl;
import com.college.growth.export.vo.ExportTaskVO;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 导出权限与有效期。 */
@ExtendWith(MockitoExtension.class)
class ProfileExportServiceTest {

    static {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ArcProfile.class);
        TableInfoHelper.initTableInfo(assistant, SysExportTask.class);
    }

    @Mock private StuStudentMapper studentMapper;
    @Mock private OrgClassMapper classMapper;
    @Mock private ArcProfileMapper profileMapper;
    @Mock private ArcProfileItemMapper itemMapper;
    @Mock private ArcFieldDefMapper fieldDefMapper;
    @Mock private ArcCertificateMapper certificateMapper;
    @Mock private ArcEventMapper eventMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private SysExportTaskMapper taskMapper;
    @Mock private StudentClassService studentClassService;
    @Mock private AuditLogService auditLogService;
    @Mock private ProfileExcelRenderer renderer;

    private ProfileExportServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProfileExportServiceImpl(studentMapper, classMapper, profileMapper, itemMapper,
                fieldDefMapper, certificateMapper, eventMapper, userMapper, taskMapper,
                studentClassService, auditLogService, renderer,
                System.getProperty("java.io.tmpdir") + "/student-growth-export-test");
        UserContext.set(new CurrentUser(9001L, UserRoleEnum.COU, false));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("student export requires all sections approved")
    void studentExportRequiresApproved() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        when(profileMapper.selectList(any())).thenReturn(profilesWithDraft());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(1001L, "2025-2026-1", null));
        assertEquals(ResultCode.EXPORT_NOT_READY.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("unknown export module is rejected")
    void unknownSectionRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.create(1001L, "2025-2026-1", List.of("basic", "unknown")));
        assertEquals(ResultCode.PARAM_INVALID.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("student can export an approved subset without all six approved")
    void studentExportsApprovedSubset() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        when(profileMapper.selectList(any())).thenReturn(List.of(
                profile("BASIC", "APPROVED"), profile("ACADEMIC", "DRAFT")));
        StuStudent student = new StuStudent();
        student.setId(1001L);
        student.setName("李明");
        student.setStudentNo("2024010101");
        when(studentMapper.selectById(1001L)).thenReturn(student);
        when(renderer.render(any())).thenReturn(new byte[]{1, 2, 3});
        when(taskMapper.insert(any(SysExportTask.class))).thenAnswer(invocation -> {
            SysExportTask task = invocation.getArgument(0);
            task.setId(9L);
            return 1;
        });

        ExportTaskVO result = service.create(1001L, "2025-2026-1", List.of("basic"));

        assertEquals("SUCCESS", result.getStatus());
        ArgumentCaptor<ProfileExportData> captor = ArgumentCaptor.forClass(ProfileExportData.class);
        verify(renderer).render(captor.capture());
        assertEquals(1, captor.getValue().getSections().size());
        assertEquals("基本信息", captor.getValue().getSections().get(0).getName());
        // 未勾选学业发展时，证书/竞赛不得进入导出数据
        assertEquals(List.of(), captor.getValue().getCertificates());
        assertEquals(List.of(), captor.getValue().getEvents());
        verify(certificateMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("expired task cannot be downloaded")
    void expiredTaskRejected() {
        SysExportTask task = task(9001L, LocalDateTime.now().minusHours(1));
        when(taskMapper.selectById(5L)).thenReturn(task);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.download(5L));
        assertEquals(ResultCode.EXPORT_EXPIRED.getCode(), ex.getResultCode().getCode());
    }

    @Test
    @DisplayName("cannot read another user's export task")
    void otherUserTaskDenied() {
        when(taskMapper.selectById(5L)).thenReturn(task(9002L, LocalDateTime.now().plusHours(1)));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.status(5L));
        assertEquals(ResultCode.DATA_SCOPE_DENIED.getCode(), ex.getResultCode().getCode());
    }

    private List<ArcProfile> profilesWithDraft() {
        List<ArcProfile> profiles = new ArrayList<>();
        for (ProfileStatusEnum status : ProfileStatusEnum.values()) {
            ArcProfile profile = new ArcProfile();
            profile.setSectionCode(status.name());
            profile.setStatus(status == ProfileStatusEnum.DRAFT ? "DRAFT" : "APPROVED");
            profiles.add(profile);
        }
        return profiles;
    }

    private ArcProfile profile(String sectionCode, String status) {
        ArcProfile profile = new ArcProfile();
        profile.setSectionCode(sectionCode);
        profile.setStatus(status);
        return profile;
    }

    private SysExportTask task(Long operatorId, LocalDateTime expireAt) {
        SysExportTask task = new SysExportTask();
        task.setId(5L);
        task.setOperatorId(operatorId);
        task.setStatus("SUCCESS");
        task.setExpireAt(expireAt);
        task.setFilePath("nope.xlsx");
        return task;
    }
}
