package com.college.growth.common.profile.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.mapper.ArcFieldDefMapper;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.log.entity.ArcChangeLog;
import com.college.growth.common.log.mapper.ArcChangeLogMapper;
import com.college.growth.common.log.service.ChangeLogService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.mapper.ArcProfileItemMapper;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.student.service.StudentMasterService;
import com.college.growth.common.student.service.StudentSyncService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 建档物化的组合链路测试：真实的 StudentSyncService + ProfileItemService +
 * ChangeLogService + ProfileCompletenessService + ProfileMaterializeService，
 * 只把仓储（Mapper）换成 mock。
 *
 * <p>既有单测把物化服务整体 mock 掉，只验证「被调了几次」；调用次数对、值写错、
 * 完成度算错、日志没落库这四类回归它都发现不了。本测试补上「值、完成度、日志」
 * 三条真实链路，防止将来的改动只在 mock 边界上自洽。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProfileMaterializeServiceIntegrationTest {

    private static final long PROFILE_ID = 10L;

    private static final long STUDENT_ID = 1001L;

    private static final String SECTION = "BASIC";

    static {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ArcProfileItem.class);
        TableInfoHelper.initTableInfo(assistant, ArcFieldDef.class);
    }

    @Mock
    private ArcFieldDefMapper fieldDefMapper;

    @Mock
    private ArcProfileItemMapper itemMapper;

    @Mock
    private ArcChangeLogMapper changeLogMapper;

    @Mock
    private ArcProfileMapper profileMapper;

    @Mock
    private StuStudentMapper studentMapper;

    private ProfileMaterializeService service;

    private ArcProfile profile;

    private final List<ArcProfileItem> inserted = new ArrayList<>();

    @BeforeEach
    void setUp() {
        FieldDefService fieldDefService = new FieldDefService(fieldDefMapper);
        ProfileItemService itemService = new ProfileItemService(itemMapper);
        ChangeLogService changeLogService = new ChangeLogService(changeLogMapper);
        StudentMasterService masterService = new StudentMasterService(studentMapper);
        StudentSyncService syncService = new StudentSyncService(masterService, fieldDefService,
                itemService, changeLogService);
        ProfileCompletenessService completenessService = new ProfileCompletenessService(
                fieldDefService, itemService, profileMapper);
        service = new ProfileMaterializeService(syncService, completenessService,
                fieldDefService, itemService);

        profile = new ArcProfile();
        profile.setId(PROFILE_ID);
        profile.setStudentId(STUDENT_ID);
        profile.setSectionCode(SECTION);
        profile.setVersion(0);

        when(fieldDefMapper.selectList(any())).thenReturn(defs());
        when(studentMapper.selectById(STUDENT_ID)).thenReturn(student());
        when(itemMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.insert(any(ArcProfileItem.class))).thenAnswer(invocation -> {
            ArcProfileItem item = invocation.getArgument(0);
            item.setId(9000L + inserted.size());
            inserted.add(item);
            return 1;
        });
        when(profileMapper.updateById(any(ArcProfile.class))).thenReturn(1);
    }

    @Test
    @DisplayName("真实链路：写入 3 个 SIS 字段、身份证加密、完成度 66.67、日志批量落一条")
    void materializesRealChain() {
        List<ArcChangeLog> logs = new ArrayList<>();
        when(changeLogMapper.insertBatch(anyList())).thenAnswer(invocation -> {
            List<ArcChangeLog> rows = invocation.getArgument(0);
            logs.addAll(rows);
            return rows.size();
        });

        int written = service.materialize(profile, defs());

        assertEquals(3, written);
        assertEquals(3, inserted.size());
        assertEquals("李明", valueOf("basic.name"));
        assertEquals("2024010101", valueOf("basic.studentNo"));
        assertNotNull(valueOf("basic.idCard"));
        assertTrue(valueOf("basic.idCard").startsWith("enc:v1:"),
                "basic.idCard 必须以密文入库，不能落明文");
        assertFalse(valueOf("basic.idCard").contains("320102200201011232"));
        assertTrue(inserted.stream().allMatch(item -> "NONE".equals(item.getConfirmStatus())));
        assertTrue(inserted.stream().allMatch(item -> Long.valueOf(0L).equals(item.getUpdatedBy())));
        verify(itemMapper, never()).update(any(), any());

        // 必填 3 个：name、studentNo 已物化，emergencyPhone 需学生自填 → 2/3 = 66.67
        assertEquals(new BigDecimal("66.67"), profile.getCompleteness());
        verify(profileMapper, times(1)).updateById(profile);

        verify(changeLogMapper, times(1)).insertBatch(anyList());
        assertEquals(3, logs.size());
        assertTrue(logs.stream().allMatch(log -> "FIELD_EDIT".equals(log.getBizType())));
        assertTrue(logs.stream().allMatch(log -> "IMPORT".equals(log.getSource())));
        assertTrue(logs.stream().allMatch(log -> "SYS".equals(log.getOperatorRole())));
        assertTrue(logs.stream().allMatch(log -> Long.valueOf(0L).equals(log.getOperatorId())));
        assertTrue(logs.stream().allMatch(log -> PROFILE_ID == log.getProfileId()));
        assertTrue(logs.stream().allMatch(log -> log.getId() != null));
        assertTrue(logs.stream().allMatch(log -> "学工系统同步".equals(log.getReason())));
        // 敏感字段的日志值只能是脱敏值，不能带出完整身份证号
        assertTrue(logs.stream().noneMatch(log -> log.getNewValue() != null
                && log.getNewValue().contains("320102200201011232")));
    }

    @Test
    @DisplayName("主数据缺失：返回 0，不写字段、不刷新完成度、不写日志")
    void skipsWhenStudentMissing() {
        when(studentMapper.selectById(STUDENT_ID)).thenReturn(null);

        assertEquals(0, service.materialize(profile, defs()));

        assertTrue(inserted.isEmpty());
        verify(itemMapper, never()).update(any(), any());
        verify(changeLogMapper, never()).insertBatch(anyList());
        verify(profileMapper, never()).updateById(any(ArcProfile.class));
    }

    private String valueOf(String fieldCode) {
        return inserted.stream()
                .filter(item -> fieldCode.equals(item.getFieldCode()))
                .map(ArcProfileItem::getValueText)
                .findFirst()
                .orElse(null);
    }

    private List<ArcFieldDef> defs() {
        return List.of(
                def("basic.name", "name", 1, 0),
                def("basic.studentNo", "student_no", 1, 0),
                def("basic.idCard", "id_card", 0, 2),
                def("basic.emergencyPhone", null, 1, 1));
    }

    private ArcFieldDef def(String fieldCode, String sourceField, int required, int sensitiveLevel) {
        ArcFieldDef def = new ArcFieldDef();
        def.setSectionCode(SECTION);
        def.setFieldCode(fieldCode);
        def.setFieldName(fieldCode);
        def.setFieldType("TEXT");
        // emergencyPhone 由学生自填，其余来自学籍主数据
        def.setSource(sourceField == null ? "STU_CFM" : "SIS");
        def.setSourceField(sourceField);
        def.setRequired(required);
        def.setSensitiveLevel(sensitiveLevel);
        def.setStatus(1);
        return def;
    }

    private StuStudent student() {
        StuStudent student = new StuStudent();
        student.setId(STUDENT_ID);
        student.setStudentNo("2024010101");
        student.setName("李明");
        student.setGender("M");
        student.setNation("汉族");
        student.setIdCard("320102200201011232");
        student.setNativePlace("江苏");
        student.setClassCode("RJ2401");
        student.setStatus(1);
        return student;
    }
}
