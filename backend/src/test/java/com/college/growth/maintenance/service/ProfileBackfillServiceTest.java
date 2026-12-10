package com.college.growth.maintenance.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.profile.service.ProfileMaterializeService;
import com.college.growth.common.result.ResultCode;
import com.college.growth.maintenance.vo.ProfileBackfillResultVO;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** 存量档案回填：分页、逐条事务、失败隔离与权限。 */
@ExtendWith(MockitoExtension.class)
class ProfileBackfillServiceTest {

    static {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), ArcProfile.class);
    }

    @Mock
    private ArcProfileMapper profileMapper;

    @Mock
    private ProfileMaterializeService materializeService;

    @Mock
    private FieldDefService fieldDefService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private ProfileBackfillService service;

    @BeforeEach
    void setUp() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, false, true, false));
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        lenient().when(fieldDefService.listActive(any())).thenReturn(List.of(def()));
        service = new ProfileBackfillService(profileMapper, materializeService, fieldDefService,
                auditLogService, transactionManager);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("按主键分页扫描：统计补齐/无需补齐，页空即停止")
    void backfillPagesAndCounts() {
        when(profileMapper.selectList(any())).thenReturn(
                List.of(profile(1L), profile(2L)), List.of());
        when(materializeService.materialize(any(ArcProfile.class), any()))
                .thenReturn(3, 0);

        ProfileBackfillResultVO result = service.backfill("BASIC", 2);

        assertEquals("BASIC", result.getSectionCode());
        assertEquals(2, result.getScannedProfiles());
        assertEquals(1, result.getUpdatedProfiles());
        assertEquals(1, result.getUnchangedProfiles());
        assertEquals(3, result.getWrittenFields());
        assertEquals(0, result.getFailedProfiles());
        assertTrue(result.getFailures().isEmpty());
        verify(materializeService, times(2)).materialize(any(ArcProfile.class), any());
        // 两页查询都带主键游标，第二页返回空即结束
        verify(profileMapper, times(2)).selectList(any());
        verify(auditLogService, times(1)).record(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("单条失败只回滚该条，其余档案继续回填")
    void backfillIsolatesFailures() {
        when(profileMapper.selectList(any())).thenReturn(
                List.of(profile(1L), profile(2L), profile(3L)), List.of());
        when(materializeService.materialize(any(ArcProfile.class), any()))
                .thenReturn(2)
                .thenThrow(new BusinessException(ResultCode.VERSION_CONFLICT))
                .thenReturn(1);

        ProfileBackfillResultVO result = service.backfill(null, 10);

        assertEquals(3, result.getScannedProfiles());
        assertEquals(2, result.getUpdatedProfiles());
        assertEquals(1, result.getFailedProfiles());
        assertEquals(3, result.getWrittenFields());
        assertEquals(1, result.getFailures().size());
        assertTrue(result.getFailures().get(0).startsWith("2："));
        verify(transactionManager, times(1)).rollback(any());
    }

    @Test
    @DisplayName("非系统管理员：EC-40302，且不扫描任何档案")
    void backfillRequiresSystemAdmin() {
        UserContext.set(new CurrentUser(9001L, UserRoleEnum.COU, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.backfill("BASIC", 200));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
        verify(profileMapper, never()).selectList(any());
        verify(materializeService, never()).materialize(any(ArcProfile.class), any());
    }

    @Test
    @DisplayName("页大小非法/板块大小写：归一化后正常回填，不中断")
    void backfillNormalizesPageSize() {
        when(profileMapper.selectList(any())).thenReturn(List.of(profile(1L)));
        when(materializeService.materialize(any(ArcProfile.class), any())).thenReturn(0);

        ProfileBackfillResultVO result = service.backfill(" basic ", 0);

        assertEquals("BASIC", result.getSectionCode());
        assertEquals(1, result.getScannedProfiles());
        assertEquals(1, result.getUnchangedProfiles());
        verify(profileMapper, times(1)).selectList(any());
    }

    private ArcProfile profile(Long id) {
        ArcProfile profile = new ArcProfile();
        profile.setId(id);
        profile.setStudentId(id + 1000);
        profile.setSectionCode("BASIC");
        profile.setAcademicYear("2026-2027-1");
        profile.setStatus("DRAFT");
        profile.setVersion(0);
        return profile;
    }

    private ArcFieldDef def() {
        ArcFieldDef def = new ArcFieldDef();
        def.setSectionCode("BASIC");
        def.setFieldCode("basic.name");
        def.setSource("SIS");
        def.setSourceField("name");
        def.setStatus(1);
        return def;
    }
}
