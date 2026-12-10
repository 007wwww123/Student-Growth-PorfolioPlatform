package com.college.growth.common.profile.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.student.service.StudentSyncService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 建档物化单测。
 *
 * <p>重点验证三件事：没有 SIS 字段的板块<b>不查字段值也不刷新完成度</b>（批次里省掉两倍查询）、
 * 有 SIS 字段时<b>把同一份 items 交给完成度计算</b>（不许重查库）、以及<b>缺 id 的新档案不能物化</b>
 * （{@code arc_profile_item.profile_id} 非空，拿 null 去写只会换一个 SQL 异常）。</p>
 */
@ExtendWith(MockitoExtension.class)
class ProfileMaterializeServiceTest {

    private static final long PROFILE_ID = 10L;

    private static final String SECTION = "BASIC";

    @Mock
    private StudentSyncService studentSyncService;

    @Mock
    private ProfileCompletenessService completenessService;

    @Mock
    private FieldDefService fieldDefService;

    @Mock
    private ProfileItemService itemService;

    private ProfileMaterializeService service;

    private ArcProfile profile;

    @BeforeEach
    void setUp() {
        service = new ProfileMaterializeService(studentSyncService, completenessService,
                fieldDefService, itemService);
        profile = new ArcProfile();
        profile.setId(PROFILE_ID);
        profile.setStudentId(1001L);
        profile.setSectionCode(SECTION);
    }

    @Test
    @DisplayName("单条入口：按板块查字段定义，写入数量原样返回")
    void materializeLoadsDefsBySectionCode() {
        List<ArcFieldDef> defs = List.of(sisDef("basic.name", "name"));
        Map<String, ArcProfileItem> items = new LinkedHashMap<>();
        when(fieldDefService.listActive(SECTION)).thenReturn(defs);
        when(itemService.loadByProfile(PROFILE_ID)).thenReturn(items);
        when(studentSyncService.fillAbsent(profile, defs, items)).thenReturn(1);

        assertEquals(1, service.materialize(profile));

        verify(completenessService).refresh(profile, items);
    }

    @Test
    @DisplayName("没有字段可补：不刷新完成度，避免无意义的 UPDATE 与版本号推进")
    void skipRefreshWhenNothingWritten() {
        List<ArcFieldDef> defs = List.of(sisDef("basic.name", "name"));
        Map<String, ArcProfileItem> items = new LinkedHashMap<>();
        when(fieldDefService.listActive(SECTION)).thenReturn(defs);
        when(itemService.loadByProfile(PROFILE_ID)).thenReturn(items);
        when(studentSyncService.fillAbsent(profile, defs, items)).thenReturn(0);

        assertEquals(0, service.materialize(profile));

        verify(completenessService, never()).refresh(any(), any());
    }

    @Test
    @DisplayName("板块没有 SIS 字段：不查字段值、不刷新完成度")
    void skipSectionWithoutSisFields() {
        List<ArcFieldDef> defs = List.of(def("academic.gpa", "MANUAL", null));

        assertEquals(0, service.materialize(profile, defs));

        verifyNoInteractions(itemService, studentSyncService, completenessService);
    }

    @Test
    @DisplayName("SIS 字段没配 source_field：整板块跳过，避免写空值")
    void skipSectionWhenSisSourceFieldBlank() {
        List<ArcFieldDef> defs = List.of(def("basic.name", "SIS", "  "));

        assertEquals(0, service.materialize(profile, defs));

        verify(studentSyncService, never()).fillAbsent(any(), any(), any());
        verifyNoInteractions(itemService, completenessService);
    }

    @Test
    @DisplayName("档案未回填 id：直接跳过，不去写 profile_id=null 的子项")
    void skipProfileWithoutId() {
        profile.setId(null);
        List<ArcFieldDef> defs = List.of(sisDef("basic.name", "name"));

        assertEquals(0, service.materialize(profile, defs));

        verifyNoInteractions(itemService, studentSyncService, completenessService);
    }

    @Test
    @DisplayName("空字段定义或 null 档案：返回 0，不查库")
    void skipEmptyInputs() {
        assertEquals(0, service.materialize(null, List.of(sisDef("basic.name", "name"))));
        assertEquals(0, service.materialize(profile, List.of()));
        assertEquals(0, service.materialize(profile, null));

        verifyNoInteractions(itemService, studentSyncService, completenessService, fieldDefService);
    }

    @Test
    @DisplayName("单条入口：板块编码为空时不查字段定义")
    void skipBlankSectionCode() {
        profile.setSectionCode("  ");

        assertEquals(0, service.materialize(profile));

        verifyNoInteractions(fieldDefService);
    }

    // ------------------------------------------------------------------

    private static ArcFieldDef sisDef(String fieldCode, String sourceField) {
        return def(fieldCode, "SIS", sourceField);
    }

    private static ArcFieldDef def(String fieldCode, String source, String sourceField) {
        ArcFieldDef def = new ArcFieldDef();
        def.setSectionCode(SECTION);
        def.setFieldCode(fieldCode);
        def.setFieldName(fieldCode);
        def.setFieldType("TEXT");
        def.setSource(source);
        def.setSourceField(sourceField);
        def.setSensitiveLevel(0);
        def.setStatus(1);
        return def;
    }
}
