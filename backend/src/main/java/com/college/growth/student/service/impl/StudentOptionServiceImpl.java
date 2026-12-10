package com.college.growth.student.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.org.entity.OrgCollege;
import com.college.growth.common.org.entity.OrgMajor;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.org.mapper.OrgCollegeMapper;
import com.college.growth.common.org.mapper.OrgMajorMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.common.util.TextUtils;
import com.college.growth.student.service.StudentOptionService;
import com.college.growth.student.vo.StudentOptionVO;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 可选学生查询实现。
 *
 * <p><b>数据范围只在服务端收口</b>：辅导员只能拿到 {@code org_class.counselor_user_id = 自己}
 * 的班级学生；查阅员（教务处 / 学院领导）可看全院学生；持临时授权的管理员可看全部；
 * 学生只返回本人；无授权的管理员直接 {@code EC-40302}。
 * 前端不传「看谁的数据」，传了也不作数。</p>
 *
 * <p>这是导航用的轻量清单：只查 {@code stu_student} 的姓名、学号、班级及其学院 / 专业归属，
 * 不触碰 {@code arc_profile_item}，因此不会绕过字段级权限，也不会触发审计。</p>
 */
@Service
public class StudentOptionServiceImpl implements StudentOptionService {

    /**
     * 单次返回上限。
     *
     * <p>选择器是「先选学生再看板块」的入口，不需要全量分页；一个辅导员带班通常在几百人以内，
     * 这里加一个硬上限，避免管理员视角把整校学生一次拉进浏览器。</p>
     */
    private static final int MAX_OPTIONS = 500;

    private final StuStudentMapper studentMapper;

    private final OrgClassMapper orgClassMapper;

    private final OrgCollegeMapper orgCollegeMapper;

    private final OrgMajorMapper orgMajorMapper;

    private final StudentClassService studentClassService;

    private final ArcProfileMapper profileMapper;

    public StudentOptionServiceImpl(StuStudentMapper studentMapper, OrgClassMapper orgClassMapper,
                                    OrgCollegeMapper orgCollegeMapper, OrgMajorMapper orgMajorMapper,
                                    StudentClassService studentClassService,
                                    ArcProfileMapper profileMapper) {
        this.studentMapper = studentMapper;
        this.orgClassMapper = orgClassMapper;
        this.orgCollegeMapper = orgCollegeMapper;
        this.orgMajorMapper = orgMajorMapper;
        this.studentClassService = studentClassService;
        this.profileMapper = profileMapper;
    }

    @Override
    public List<StudentOptionVO> listOptions(String classCode, String keyword) {
        CurrentUser user = UserContext.get();
        if (user == null || !user.canReadBusinessData()) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "管理员默认无业务数据权限");
        }
        String normalizedClass = normalize(classCode);
        String normalizedKeyword = normalize(keyword);
        if (user.isStudent()) {
            return selfOptions(user, normalizedKeyword);
        }

        // 辅导员按带班收口；查阅员与持授权管理员的范围是全院 / 全部班级，counselorId 为 null。
        Long counselorId = user.isCounselor() ? requireCounselorId(user) : null;
        Map<String, OrgClass> scopedClasses = loadScopedClasses(counselorId, normalizedClass);
        if (scopedClasses.isEmpty()) {
            return List.of();
        }

        LambdaQueryWrapper<StuStudent> wrapper = Wrappers.<StuStudent>lambdaQuery()
                .in(StuStudent::getClassCode, scopedClasses.keySet())
                .orderByAsc(StuStudent::getClassCode)
                .orderByAsc(StuStudent::getStudentNo)
                .last("limit " + MAX_OPTIONS);
        if (normalizedKeyword != null) {
            wrapper.and(nested -> nested.like(StuStudent::getName, normalizedKeyword)
                    .or()
                    .like(StuStudent::getStudentNo, normalizedKeyword));
        }
        return toOptions(studentMapper.selectList(wrapper), scopedClasses);
    }

    /**
     * 学生有档案的学年清单。
     *
     * <p>权限用与板块详情完全相同的一把尺子（{@link StudentClassService#requireStudentScope}）：
     * 辅导员限本班、查阅员全院、学生限本人、管理员需临时授权。带班判定取学籍主数据里的班级，
     * 与学年无关，因此这里传当前学年即可，不必逐年判定。</p>
     */
    @Override
    public List<String> listAcademicYears(Long studentId) {
        CurrentUser user = UserContext.get();
        if (user == null || !user.canReadBusinessData()) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "管理员默认无业务数据权限");
        }
        studentClassService.requireStudentScope(studentId, AcademicYearUtils.current(), user);
        List<Object> years = profileMapper.selectObjs(Wrappers.<ArcProfile>lambdaQuery()
                .select(ArcProfile::getAcademicYear)
                .eq(ArcProfile::getStudentId, studentId)
                .groupBy(ArcProfile::getAcademicYear)
                .orderByDesc(ArcProfile::getAcademicYear));
        List<String> result = new ArrayList<>();
        for (Object year : years) {
            String text = year == null ? null : String.valueOf(year).trim();
            if (!TextUtils.isBlank(text)) {
                result.add(text);
            }
        }
        return result;
    }

    /** 辅导员必须有合法用户 ID，否则数据范围无从判定，宁可报错也不返回全量。 */
    private Long requireCounselorId(CurrentUser user) {
        if (user.userId() == null || user.userId() <= 0) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "缺少辅导员身份，无法选择学生档案");
        }
        return user.userId();
    }

    /**
     * 取数据范围内的班级（按班级编码建索引，便于回填班级名与学院 / 专业）。
     *
     * @param counselorId 辅导员 ID；null 表示不限（持授权的管理员或查阅员）
     * @param classCode   指定班级；非空时必须落在数据范围内，否则区分「不存在」与「越权」
     */
    private Map<String, OrgClass> loadScopedClasses(Long counselorId, String classCode) {
        List<OrgClass> classes = orgClassMapper.selectList(Wrappers.<OrgClass>lambdaQuery()
                .eq(counselorId != null, OrgClass::getCounselorUserId, counselorId)
                .orderByAsc(OrgClass::getClassCode));
        Map<String, OrgClass> byCode = new LinkedHashMap<>();
        for (OrgClass item : classes) {
            if (!TextUtils.isBlank(item.getClassCode())) {
                byCode.put(item.getClassCode(), item);
            }
        }
        if (classCode == null) {
            return byCode;
        }
        OrgClass target = byCode.get(classCode);
        if (target != null) {
            Map<String, OrgClass> single = new LinkedHashMap<>();
            single.put(classCode, target);
            return single;
        }
        // 不在数据范围内：班级本身不存在是参数问题，存在但不是我带的是越权，两种提示不能混
        OrgClass exists = orgClassMapper.selectOne(Wrappers.<OrgClass>lambdaQuery()
                .eq(OrgClass::getClassCode, classCode)
                .last("limit 1"));
        if (exists == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "班级不存在：" + classCode);
        }
        throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "只能查看本班学生");
    }

    /** 学生角色只返回本人：用于接口自洽，页面侧学生不需要选择器。 */
    private List<StudentOptionVO> selfOptions(CurrentUser user, String keyword) {
        StuStudent student = user.userId() == null ? null : studentMapper.selectById(user.userId());
        if (student == null) {
            return List.of();
        }
        if (keyword != null
                && !contains(student.getName(), keyword)
                && !contains(student.getStudentNo(), keyword)) {
            return List.of();
        }
        return List.of(toOption(student, null));
    }

    private List<StudentOptionVO> toOptions(List<StuStudent> students, Map<String, OrgClass> classes) {
        Map<Long, OrgCollege> colleges = new HashMap<>();
        for (OrgCollege college : orgCollegeMapper.selectList(Wrappers.<OrgCollege>lambdaQuery())) {
            colleges.put(college.getId(), college);
        }
        Map<Long, OrgMajor> majors = new HashMap<>();
        for (OrgMajor major : orgMajorMapper.selectList(Wrappers.<OrgMajor>lambdaQuery())) {
            majors.put(major.getId(), major);
        }
        List<StudentOptionVO> options = new ArrayList<>();
        for (StuStudent student : students) {
            options.add(toOption(student, classes.get(student.getClassCode()), colleges, majors));
        }
        return options;
    }

    private StudentOptionVO toOption(StuStudent student, OrgClass orgClass) {
        return toOption(student, orgClass, Map.of(), Map.of());
    }

    private StudentOptionVO toOption(StuStudent student, OrgClass orgClass,
                                     Map<Long, OrgCollege> colleges, Map<Long, OrgMajor> majors) {
        StudentOptionVO vo = new StudentOptionVO();
        vo.setStudentId(student.getId());
        vo.setStudentName(student.getName());
        vo.setStudentNo(student.getStudentNo());
        vo.setClassCode(student.getClassCode());
        vo.setClassName(classNameOf(student.getClassCode(), orgClass));
        if (orgClass != null) {
            vo.setGradeYear(orgClass.getGradeYear());
            OrgMajor major = orgClass.getMajorId() == null ? null : majors.get(orgClass.getMajorId());
            if (major != null) {
                vo.setMajorName(major.getMajorName());
            } else if (!TextUtils.isBlank(orgClass.getMajorName())) {
                vo.setMajorName(orgClass.getMajorName());
            }
            OrgCollege college = orgClass.getCollegeId() == null ? null
                    : colleges.get(orgClass.getCollegeId());
            if (college != null) {
                vo.setCollegeCode(college.getCollegeCode());
                vo.setCollegeName(college.getCollegeName());
            }
        }
        return vo;
    }

    /** 班级名缺失时回落班级编码，避免选择器出现空白项。 */
    private String classNameOf(String classCode, OrgClass orgClass) {
        if (orgClass != null && !TextUtils.isBlank(orgClass.getClassName())) {
            return orgClass.getClassName();
        }
        return classCode;
    }

    private boolean contains(String text, String keyword) {
        return text != null && text.contains(keyword);
    }

    private String normalize(String value) {
        return TextUtils.isBlank(value) ? null : value.trim();
    }
}
