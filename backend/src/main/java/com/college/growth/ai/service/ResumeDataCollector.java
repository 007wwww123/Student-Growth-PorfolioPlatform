package com.college.growth.ai.service;

import com.college.growth.academic.record.service.AcademicRecordService;
import com.college.growth.academic.record.vo.AcademicRecordVO;
import com.college.growth.academic.record.vo.CertificateVO;
import com.college.growth.academic.record.vo.EventVO;
import com.college.growth.academic.record.vo.RankVO;
import com.college.growth.common.enums.SectionCodeEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.FieldValueCodec;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.service.ProfileItemService;
import com.college.growth.common.profile.service.ProfileLocator;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.TextUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 简历事实采集：读档案 → 过滤 → 渲染成可发给模型的文本。
 *
 * <p>过滤口径是安全边界，不能省：</p>
 * <ol>
 *   <li>只取基本信息 / 学业发展 / 兴趣特长 / 职业规划四个板块；<b>生活心理与导师寄语不参与</b>，
 *       前者含压力自评、重大事件等敏感内容，后者含辅导员内部备注；</li>
 *   <li>字段定义里 {@code sensitive_level > 0} 的一律丢弃，再叠加一份联系方式与身份证的
 *       显式黑名单，避免将来新增字段时只改配置不改代码就泄露；</li>
 *   <li>附件、成绩轨迹等入口字段（FILE / RANK_MATRIX）丢弃，成绩另走学业成果的结构化数据。</li>
 * </ol>
 *
 * <p>不做范围校验：调用方（{@code AiServiceImpl}）已限定为「学生本人」，数据范围由它收口。</p>
 */
@Component
public class ResumeDataCollector {

    private static final List<SectionCodeEnum> RESUME_SECTIONS = List.of(
            SectionCodeEnum.BASIC, SectionCodeEnum.ACADEMIC,
            SectionCodeEnum.INTEREST, SectionCodeEnum.CAREER);

    /**
     * 无论 sensitive_level 如何配置都不外发的字段。
     *
     * <p>身份证、手机号、邮箱、紧急联系人属于个人联系信息，简历正文用不到；
     * 宁可不生成联系方式，也不把学生通讯录发给第三方模型。</p>
     */
    private static final Set<String> DENY_FIELDS = Set.of(
            "basic.idCard", "basic.phone", "basic.email", "basic.emergencyContact",
            "basic.emergencyPhone", "basic.photo", "basic.dormNo",
            "basic.econLevel", "basic.familyStructure");

    /** 抬头里已有的信息，不再在「基本信息」分段重复。 */
    private static final Set<String> HEADER_FIELDS = Set.of(
            "basic.name", "basic.studentNo", "basic.classId", "basic.majorId");

    private static final Set<String> SKIP_FIELD_TYPES = Set.of("FILE", "RANK_MATRIX");

    private static final String PASSED = "PASSED";

    private static final int MAX_LINES_PER_SECTION = 12;

    private static final int MAX_RECORD_LINES = 6;

    private static final int MAX_VALUE_CHARS = 300;

    private final StuStudentMapper studentMapper;

    private final StudentClassService studentClassService;

    private final ProfileLocator profileLocator;

    private final ProfileItemService itemService;

    private final FieldDefService fieldDefService;

    private final AcademicRecordService academicRecordService;

    public ResumeDataCollector(StuStudentMapper studentMapper,
                               StudentClassService studentClassService,
                               ProfileLocator profileLocator,
                               ProfileItemService itemService,
                               FieldDefService fieldDefService,
                               AcademicRecordService academicRecordService) {
        this.studentMapper = studentMapper;
        this.studentClassService = studentClassService;
        this.profileLocator = profileLocator;
        this.itemService = itemService;
        this.fieldDefService = fieldDefService;
        this.academicRecordService = academicRecordService;
    }

    /** 采集某学生某学年的简历事实。 */
    public ResumeFacts collect(Long studentId, String academicYear) {
        StuStudent student = studentMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "学生不存在或已删除");
        }

        Map<String, String> header = new LinkedHashMap<>();
        header.put("姓名", text(student.getName()));
        header.put("学号", text(student.getStudentNo()));
        if (student.getEnrollmentYear() != null) {
            header.put("入学年份", String.valueOf(student.getEnrollmentYear()));
        }
        OrgClass orgClass = studentClassService.findClass(studentId, academicYear);
        if (orgClass != null) {
            header.put("班级", text(orgClass.getClassName()));
            header.put("专业", text(orgClass.getMajorName()));
        }
        header.put("学年", academicYear);

        List<ResumeFacts.FactSection> sections = new ArrayList<>();
        for (SectionCodeEnum section : RESUME_SECTIONS) {
            sections.add(collectSection(studentId, academicYear, section));
        }
        sections.add(collectAcademicRecords(studentId, academicYear));
        return new ResumeFacts(header, sections);
    }

    private ResumeFacts.FactSection collectSection(Long studentId, String academicYear, SectionCodeEnum section) {
        List<String> lines = new ArrayList<>();
        ArcProfile profile = profileLocator.find(studentId, section.name(), academicYear);
        if (profile == null) {
            return new ResumeFacts.FactSection(section.getLabel(), lines);
        }
        Map<String, ArcProfileItem> items = itemService.loadByProfile(profile.getId());
        for (ArcFieldDef def : fieldDefService.listActive(section.name())) {
            if (lines.size() >= MAX_LINES_PER_SECTION) {
                break;
            }
            if (!isSafe(def)) {
                continue;
            }
            String value = formatValue(FieldValueCodec.read(def, items.get(def.getFieldCode())));
            if (value == null) {
                continue;
            }
            lines.add(def.getFieldName() + "：" + value);
        }
        return new ResumeFacts.FactSection(section.getLabel(), lines);
    }

    private boolean isSafe(ArcFieldDef def) {
        if (def.getFieldCode() == null || DENY_FIELDS.contains(def.getFieldCode())) {
            return false;
        }
        if (SECTION_BASIC.equals(def.getSectionCode()) && HEADER_FIELDS.contains(def.getFieldCode())) {
            return false;
        }
        if (def.getSensitiveLevel() != null && def.getSensitiveLevel() > 0) {
            return false;
        }
        return !SKIP_FIELD_TYPES.contains(def.getFieldType());
    }

    private static final String SECTION_BASIC = "BASIC";

    /**
     * 学业成果：只取已认定（PASSED）的证书与竞赛，成绩按学年倒序取最近几条。
     *
     * <p>未认定的记录只是学生自述，写进简历再让模型润色等于把「待核实」包装成「已获得」，
     * 因此不参与生成。</p>
     */
    private ResumeFacts.FactSection collectAcademicRecords(Long studentId, String academicYear) {
        List<String> lines = new ArrayList<>();
        AcademicRecordVO records = academicRecordService.records(studentId, academicYear);
        if (records == null) {
            return new ResumeFacts.FactSection("学业成果", lines);
        }
        if (records.getRanks() != null) {
            records.getRanks().stream()
                    .filter(Objects::nonNull)
                    .limit(MAX_RECORD_LINES)
                    .map(this::formatRank)
                    .filter(Objects::nonNull)
                    .forEach(lines::add);
        }
        if (records.getCertificates() != null) {
            records.getCertificates().stream()
                    .filter(item -> item != null && PASSED.equals(item.getVerifyStatus()))
                    .limit(MAX_RECORD_LINES)
                    .map(this::formatCertificate)
                    .filter(Objects::nonNull)
                    .forEach(lines::add);
        }
        if (records.getEvents() != null) {
            records.getEvents().stream()
                    .filter(item -> item != null && PASSED.equals(item.getVerifyStatus()))
                    .limit(MAX_RECORD_LINES)
                    .map(this::formatEvent)
                    .filter(Objects::nonNull)
                    .forEach(lines::add);
        }
        return new ResumeFacts.FactSection("学业成果", lines);
    }

    private String formatRank(RankVO rank) {
        if (TextUtils.isBlank(rank.getAcademicYear())) {
            return null;
        }
        StringBuilder line = new StringBuilder(rank.getAcademicYear()).append("：");
        boolean hasNumber = false;
        if (rank.getGpa() != null) {
            line.append("GPA ").append(rank.getGpa());
            hasNumber = true;
        }
        if (rank.getClassRank() != null) {
            line.append(hasNumber ? "，" : "").append("班级排名 ").append(rank.getClassRank());
            hasNumber = true;
        }
        if (rank.getMajorRank() != null) {
            line.append(hasNumber ? "，" : "").append("专业排名 ").append(rank.getMajorRank());
            hasNumber = true;
        }
        return hasNumber ? line.toString() : null;
    }

    private String formatCertificate(CertificateVO certificate) {
        if (TextUtils.isBlank(certificate.getCertName())) {
            return null;
        }
        StringBuilder line = new StringBuilder(certificate.getCertName().trim());
        if (!TextUtils.isBlank(certificate.getCertType())) {
            line.append("（").append(certificate.getCertType().trim());
            if (!TextUtils.isBlank(certificate.getScore())) {
                line.append("，成绩 ").append(certificate.getScore().trim());
            }
            if (certificate.getObtainDate() != null) {
                line.append("，").append(certificate.getObtainDate());
            }
            line.append("）");
        } else if (certificate.getObtainDate() != null) {
            line.append("（").append(certificate.getObtainDate()).append("）");
        }
        return line.toString();
    }

    private String formatEvent(EventVO event) {
        if (TextUtils.isBlank(event.getTitle())) {
            return null;
        }
        StringBuilder line = new StringBuilder(event.getTitle().trim());
        List<String> meta = new ArrayList<>();
        if (!TextUtils.isBlank(event.getLevel())) {
            meta.add(event.getLevel().trim());
        }
        if (!TextUtils.isBlank(event.getRoleName())) {
            meta.add("角色 " + event.getRoleName().trim());
        }
        if (event.getStartDate() != null) {
            meta.add(formatPeriod(event.getStartDate(), event.getEndDate()));
        }
        if (!meta.isEmpty()) {
            line.append("（").append(String.join("，", meta)).append("）");
        }
        String description = text(event.getDescription());
        if (description != null) {
            line.append("：").append(description);
        }
        return line.toString();
    }

    private String formatPeriod(LocalDate start, LocalDate end) {
        return end == null || end.equals(start) ? start.toString() : start + " 至 " + end;
    }

    /**
     * 把字段值转成一行文本：数组用顿号连接，换行压成空格，超长截断。
     *
     * <p>截断放在发往模型之前，保证单一字段（例如 300 字的兴趣描述）不会把
     * 整个提示词撑爆；截断后仍保留可读前缀，模型能判断「信息到此为止」。</p>
     */
    private String formatValue(Object value) {
        if (value == null) {
            return null;
        }
        String text;
        if (value instanceof List<?> list) {
            List<String> parts = list.stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(part -> !part.isEmpty())
                    .toList();
            if (parts.isEmpty()) {
                return null;
            }
            text = String.join("、", parts);
        } else {
            text = String.valueOf(value).trim();
        }
        if (text.isEmpty()) {
            return null;
        }
        text = text.replace('\n', ' ').replace('\r', ' ').replaceAll("\\s{2,}", " ");
        return text.length() <= MAX_VALUE_CHARS ? text : text.substring(0, MAX_VALUE_CHARS) + "…";
    }

    private String text(String value) {
        return TextUtils.isBlank(value) ? null : value.trim();
    }
}
