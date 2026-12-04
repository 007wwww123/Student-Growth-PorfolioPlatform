package com.college.growth.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.college.growth.academic.record.service.AcademicRecordService;
import com.college.growth.academic.record.vo.AcademicRecordVO;
import com.college.growth.academic.record.vo.CertificateVO;
import com.college.growth.academic.record.vo.EventVO;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.service.ProfileItemService;
import com.college.growth.common.profile.service.ProfileLocator;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 采集器单测：敏感字段与生活心理/导师寄语不得进入提示词，
 * 未认定的证书/竞赛不得写成既成事实。
 */
@ExtendWith(MockitoExtension.class)
class ResumeDataCollectorTest {

    private static final String YEAR = "2025-2026-1";

    private static final long STUDENT_ID = 1001L;

    @Mock
    private StuStudentMapper studentMapper;

    @Mock
    private StudentClassService studentClassService;

    @Mock
    private ProfileLocator profileLocator;

    @Mock
    private ProfileItemService itemService;

    @Mock
    private FieldDefService fieldDefService;

    @Mock
    private AcademicRecordService academicRecordService;

    private ResumeDataCollector collector;

    @BeforeEach
    void setUp() {
        collector = new ResumeDataCollector(studentMapper, studentClassService, profileLocator,
                itemService, fieldDefService, academicRecordService);
    }

    @Test
    @DisplayName("过滤敏感字段与敏感板块，只保留已认定的成果")
    void excludesSensitiveAndUnverified() {
        when(studentMapper.selectById(STUDENT_ID)).thenReturn(student());
        OrgClass orgClass = new OrgClass();
        orgClass.setClassName("软件2401");
        orgClass.setMajorName("软件工程");
        when(studentClassService.findClass(STUDENT_ID, YEAR)).thenReturn(orgClass);

        ArcProfile basic = new ArcProfile();
        basic.setId(11L);
        when(profileLocator.find(STUDENT_ID, "BASIC", YEAR)).thenReturn(basic);
        when(itemService.loadByProfile(11L)).thenReturn(Map.of(
                "basic.gender", item("男"),
                "basic.idCard", item("110101199001011234")));
        when(fieldDefService.listActive("BASIC")).thenReturn(List.of(
                def("basic.gender", "性别", "RADIO", 0),
                def("basic.idCard", "身份证号", "TEXT", 2)));

        AcademicRecordVO records = new AcademicRecordVO();
        records.setRanks(List.of());
        records.setCertificates(List.of(certificate()));
        records.setEvents(List.of(event()));
        when(academicRecordService.records(STUDENT_ID, YEAR)).thenReturn(records);

        ResumeFacts facts = collector.collect(STUDENT_ID, YEAR);
        String text = facts.toPromptText();

        assertTrue(text.contains("性别：男"));
        assertTrue(text.contains("大学英语四级（CET-4）"));
        assertTrue(text.contains("软件2401"));
        assertFalse(text.contains("110101199001011234"), "身份证不得进入提示词");
        assertFalse(text.contains("蓝桥杯"), "未认定的竞赛不得进入简历");
        // 生活心理与导师寄语不在采集范围，连查询都不应发生
        verify(profileLocator, never()).find(STUDENT_ID, "LIFE", YEAR);
        verify(profileLocator, never()).find(STUDENT_ID, "MENTOR", YEAR);
        // 附件/矩阵入口字段不应按普通文本读取
        assertFalse(text.contains("basic."), "提示词里不应出现字段编码");
    }

    @Test
    @DisplayName("没有任何板块内容时返回空事实集")
    void emptyWhenNoProfiles() {
        when(studentMapper.selectById(STUDENT_ID)).thenReturn(student());
        when(academicRecordService.records(STUDENT_ID, YEAR)).thenReturn(null);

        ResumeFacts facts = collector.collect(STUDENT_ID, YEAR);

        assertTrue(facts.isEmpty());
    }

    @Test
    @DisplayName("学生不存在返回 EC-40003，而不是生成空简历")
    void rejectsMissingStudent() {
        when(studentMapper.selectById(STUDENT_ID)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> collector.collect(STUDENT_ID, YEAR));

        assertEquals(ResultCode.PARAM_INVALID, error.getResultCode());
    }

    private StuStudent student() {
        StuStudent student = new StuStudent();
        student.setId(STUDENT_ID);
        student.setName("李明");
        student.setStudentNo("2024010101");
        student.setEnrollmentYear(2024);
        return student;
    }

    private ArcProfileItem item(String value) {
        ArcProfileItem item = new ArcProfileItem();
        item.setValueText(value);
        return item;
    }

    private ArcFieldDef def(String code, String name, String type, int sensitiveLevel) {
        ArcFieldDef def = new ArcFieldDef();
        def.setSectionCode("BASIC");
        def.setFieldCode(code);
        def.setFieldName(name);
        def.setFieldType(type);
        def.setSensitiveLevel(sensitiveLevel);
        def.setStatus(1);
        return def;
    }

    private CertificateVO certificate() {
        CertificateVO certificate = new CertificateVO();
        certificate.setCertName("大学英语四级（CET-4）");
        certificate.setCertType("外语");
        certificate.setObtainDate(LocalDate.of(2025, 6, 1));
        certificate.setVerifyStatus("PASSED");
        return certificate;
    }

    private EventVO event() {
        EventVO event = new EventVO();
        event.setTitle("蓝桥杯");
        event.setLevel("PROVINCE");
        event.setStartDate(LocalDate.of(2025, 4, 1));
        event.setVerifyStatus("PENDING");
        return event;
    }
}
