package com.college.growth.student.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.entity.OrgCollege;
import com.college.growth.common.org.entity.OrgMajor;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.org.mapper.OrgCollegeMapper;
import com.college.growth.common.org.mapper.OrgMajorMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.student.service.impl.StudentOptionServiceImpl;
import com.college.growth.student.vo.StudentOptionVO;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 可选学生清单单测。
 *
 * <p>风险点只有一个但很关键：数据范围必须在服务端收口。辅导员传别人的班号、
 * 无授权管理员调用、学生的越界查询都必须被拒，而不是靠前端不显示。
 * SQL 的条件拼装由真库联调覆盖。</p>
 */
@ExtendWith(MockitoExtension.class)
class StudentOptionServiceTest {

    private static final long COUNSELOR_ID = 9001L;

    @Mock
    private StuStudentMapper studentMapper;

    @Mock
    private OrgClassMapper orgClassMapper;

    @Mock
    private OrgCollegeMapper orgCollegeMapper;

    @Mock
    private OrgMajorMapper orgMajorMapper;

    private StudentOptionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StudentOptionServiceImpl(studentMapper, orgClassMapper,
                orgCollegeMapper, orgMajorMapper);
        lenient().when(orgClassMapper.selectOne(any())).thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("辅导员：只返回带班学生，班级名回填，缺失时回落班级编码")
    void counselorSeesOwnClassOnly() {
        UserContext.set(new CurrentUser(COUNSELOR_ID, UserRoleEnum.COU, false));
        when(orgClassMapper.selectList(any()))
                .thenReturn(List.of(orgClass("RJ2401", "软件2401", COUNSELOR_ID)));
        when(studentMapper.selectList(any()))
                .thenReturn(List.of(student(1001L, "李明", "2024010101", "RJ2401"),
                        student(1002L, "王芳", "2024010102", "RJ2401")));

        List<StudentOptionVO> options = service.listOptions(null, null);

        assertEquals(2, options.size());
        assertEquals("李明", options.get(0).getStudentName());
        assertEquals("软件2401", options.get(0).getClassName());
        assertEquals("2024010101", options.get(0).getStudentNo());
    }

    @Test
    @DisplayName("辅导员带班为空：直接返回空清单，不去查学生表")
    void counselorWithoutClassReturnsEmpty() {
        UserContext.set(new CurrentUser(COUNSELOR_ID, UserRoleEnum.COU, false));
        when(orgClassMapper.selectList(any())).thenReturn(List.of());

        assertTrue(service.listOptions(null, null).isEmpty());
    }

    @Test
    @DisplayName("辅导员传非本班编码：班级存在但无权，返回 EC-40302")
    void counselorForeignClassDenied() {
        UserContext.set(new CurrentUser(COUNSELOR_ID, UserRoleEnum.COU, false));
        when(orgClassMapper.selectList(any()))
                .thenReturn(List.of(orgClass("RJ2401", "软件2401", COUNSELOR_ID)));
        when(orgClassMapper.selectOne(any()))
                .thenReturn(orgClass("DZ2401", "电子2401", 9002L));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listOptions("DZ2401", null));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
    }

    @Test
    @DisplayName("班级不存在：返回参数错误 EC-40003，而不是越权提示")
    void unknownClassIsParamError() {
        UserContext.set(new CurrentUser(COUNSELOR_ID, UserRoleEnum.COU, false));
        when(orgClassMapper.selectList(any()))
                .thenReturn(List.of(orgClass("RJ2401", "软件2401", COUNSELOR_ID)));
        when(orgClassMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listOptions("XX9999", null));

        assertEquals(ResultCode.PARAM_INVALID, ex.getResultCode());
    }

    @Test
    @DisplayName("无临时授权的管理员：默认无业务数据权限，EC-40302")
    void adminWithoutGrantDenied() {
        UserContext.set(new CurrentUser(9004L, UserRoleEnum.ADMIN, false));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listOptions(null, null));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
    }

    @Test
    @DisplayName("持授权的管理员：不限班级，可返回全部学生")
    void adminWithGrantSeesAll() {
        UserContext.set(new CurrentUser(9003L, UserRoleEnum.ADMIN, true));
        when(orgClassMapper.selectList(any()))
                .thenReturn(List.of(orgClass("RJ2401", "软件2401", COUNSELOR_ID),
                        orgClass("DZ2401", "电子2401", 9002L)));
        when(studentMapper.selectList(any()))
                .thenReturn(List.of(student(1001L, "李明", "2024010101", "RJ2401"),
                        student(1004L, "赵敏", "2024010301", "DZ2401")));

        List<StudentOptionVO> options = service.listOptions(null, null);

        assertEquals(2, options.size());
        assertEquals("电子2401", options.get(1).getClassName());
    }

    @Test
    @DisplayName("学生角色：只返回本人，关键字不匹配时为空")
    void studentSeesSelfOnly() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        when(studentMapper.selectById(1001L)).thenReturn(student(1001L, "李明", "2024010101", "RJ2401"));

        List<StudentOptionVO> options = service.listOptions(null, null);
        assertEquals(1, options.size());
        assertEquals(1001L, options.get(0).getStudentId());

        assertTrue(service.listOptions(null, "赵敏").isEmpty());
    }

    @Test
    @DisplayName("查阅员：范围是全院学生，跨辅导员班级全部返回，并带回学院/专业")
    void viewerSeesWholeCollege() {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));
        OrgClass software = orgClass("RJ2401", "软件2401", COUNSELOR_ID);
        software.setId(2001L);
        software.setCollegeId(3001L);
        software.setMajorId(3101L);
        software.setGradeYear(2024);
        OrgClass electronic = orgClass("DZ2401", "电子2401", 9002L);
        electronic.setId(2002L);
        electronic.setCollegeId(3001L);
        electronic.setMajorId(3102L);
        electronic.setGradeYear(2024);
        when(orgClassMapper.selectList(any())).thenReturn(List.of(software, electronic));
        when(studentMapper.selectList(any()))
                .thenReturn(List.of(student(1001L, "李明", "2024010101", "RJ2401"),
                        student(1004L, "赵敏", "2024010301", "DZ2401")));
        OrgCollege college = new OrgCollege();
        college.setId(3001L);
        college.setCollegeCode("ZJGCS");
        college.setCollegeName("卓越工程师学院");
        when(orgCollegeMapper.selectList(any())).thenReturn(List.of(college));
        OrgMajor softwareMajor = new OrgMajor();
        softwareMajor.setId(3101L);
        softwareMajor.setMajorName("软件工程");
        OrgMajor electronicMajor = new OrgMajor();
        electronicMajor.setId(3102L);
        electronicMajor.setMajorName("电子信息工程");
        when(orgMajorMapper.selectList(any())).thenReturn(List.of(softwareMajor, electronicMajor));

        List<StudentOptionVO> options = service.listOptions(null, null);

        assertEquals(2, options.size());
        assertEquals("软件2401", options.get(0).getClassName());
        assertEquals("软件工程", options.get(0).getMajorName());
        assertEquals("卓越工程师学院", options.get(0).getCollegeName());
        assertEquals("ZJGCS", options.get(0).getCollegeCode());
        assertEquals(2024, options.get(0).getGradeYear());
        assertEquals("电子信息工程", options.get(1).getMajorName());
    }

    private OrgClass orgClass(String code, String name, Long counselorId) {
        OrgClass orgClass = new OrgClass();
        orgClass.setClassCode(code);
        orgClass.setClassName(name);
        orgClass.setCounselorUserId(counselorId);
        return orgClass;
    }

    private StuStudent student(Long id, String name, String no, String classCode) {
        StuStudent student = new StuStudent();
        student.setId(id);
        student.setName(name);
        student.setStudentNo(no);
        student.setClassCode(classCode);
        return student;
    }
}
