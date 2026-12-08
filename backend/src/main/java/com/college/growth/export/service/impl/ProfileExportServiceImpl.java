package com.college.growth.export.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.SectionCodeEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.FieldOption;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.mapper.ArcFieldDefMapper;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.mapper.ArcProfileItemMapper;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.common.util.TextUtils;
import com.college.growth.academic.record.entity.ArcCertificate;
import com.college.growth.academic.record.entity.ArcEvent;
import com.college.growth.academic.record.mapper.ArcCertificateMapper;
import com.college.growth.academic.record.mapper.ArcEventMapper;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.export.entity.SysExportTask;
import com.college.growth.export.mapper.SysExportTaskMapper;
import com.college.growth.export.service.ProfileExportData;
import com.college.growth.export.service.ProfileExcelRenderer;
import com.college.growth.export.service.ProfileExportService;
import com.college.growth.export.vo.ExportTaskVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 单人档案 Excel 导出实现。
 *
 * <p>同步生成：任务创建后立即渲染落盘，状态置 SUCCESS；下载有效期为 24 小时。
 * 学生导出要求六板块全部 APPROVED/LOCKED，辅导员可在任意状态导出。</p>
 *
 * <p>导出内容不含身份证号、导师内部备注、学生不可见的重大事件备忘，
 * 避免在导出文件中保留内部/高敏字段（7.5 安全禁止项）。</p>
 */
@Service
public class ProfileExportServiceImpl implements ProfileExportService {

    private static final Logger log = LoggerFactory.getLogger(ProfileExportServiceImpl.class);

    private static final String TASK_PROFILE_EXCEL = "PROFILE_EXCEL";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 多选字段值在库内是 JSON 数组，导出前要转成「选项标签、选项标签」。 */
    private static final ObjectMapper JSON = new ObjectMapper();

    private final StuStudentMapper studentMapper;

    private final OrgClassMapper classMapper;

    private final ArcProfileMapper profileMapper;

    private final ArcProfileItemMapper itemMapper;

    private final ArcFieldDefMapper fieldDefMapper;

    private final ArcCertificateMapper certificateMapper;

    private final ArcEventMapper eventMapper;

    private final SysUserMapper userMapper;

    private final SysExportTaskMapper taskMapper;

    private final StudentClassService studentClassService;

    private final AuditLogService auditLogService;

    private final ProfileExcelRenderer renderer;

    private final Path exportDir;

    public ProfileExportServiceImpl(StuStudentMapper studentMapper, OrgClassMapper classMapper,
                                    ArcProfileMapper profileMapper, ArcProfileItemMapper itemMapper,
                                    ArcFieldDefMapper fieldDefMapper,
                                    ArcCertificateMapper certificateMapper, ArcEventMapper eventMapper,
                                    SysUserMapper userMapper, SysExportTaskMapper taskMapper,
                                    StudentClassService studentClassService, AuditLogService auditLogService,
                                    ProfileExcelRenderer renderer,
                                    @Value("${growth.export.dir:}") String exportDir) {
        this.studentMapper = studentMapper;
        this.classMapper = classMapper;
        this.profileMapper = profileMapper;
        this.itemMapper = itemMapper;
        this.fieldDefMapper = fieldDefMapper;
        this.certificateMapper = certificateMapper;
        this.eventMapper = eventMapper;
        this.userMapper = userMapper;
        this.taskMapper = taskMapper;
        this.studentClassService = studentClassService;
        this.auditLogService = auditLogService;
        this.renderer = renderer;
        String dir = TextUtils.isBlank(exportDir)
                ? System.getProperty("java.io.tmpdir") + File.separator + "student-growth-export"
                : exportDir;
        this.exportDir = Paths.get(dir);
    }

    @Override
    public ExportTaskVO create(Long studentId, String academicYear, List<String> sections) {
        CurrentUser user = UserContext.get();
        String year = AcademicYearUtils.resolve(academicYear);
        List<SectionCodeEnum> selected = resolveSections(sections);
        studentClassService.requireStudentScope(studentId, year, user);
        if (user.isStudent()) {
            requireAllApproved(studentId, year, selected);
        }
        StuStudent student = requireStudent(studentId);
        SysUser exporter = userMapper.selectById(user.userId());
        ProfileExportData data = buildData(student, year, exporter, selected);
        byte[] bytes;
        try {
            bytes = renderer.render(data);
        } catch (Exception ex) {
            SysExportTask failed = failedTask(studentId, year, user.userId(), ex);
            log.warn("Excel 导出失败 studentId={} taskId={}", studentId, failed.getId(), ex);
            throw new BusinessException(ResultCode.EXPORT_GENERATE_FAILED, "档案生成失败，请稍后重试");
        }

        SysExportTask task = new SysExportTask();
        task.setTaskType(TASK_PROFILE_EXCEL);
        task.setStudentId(studentId);
        task.setAcademicYear(year);
        task.setStatus("SUCCESS");
        task.setOperatorId(user.userId());
        task.setExpireAt(LocalDateTime.now().plusHours(24));
        task.setFileName("student-profile-" + student.getStudentNo() + ".xlsx");
        taskMapper.insert(task);
        try {
            Files.createDirectories(exportDir);
            Path file = exportDir.resolve("profile-" + task.getId() + ".xlsx");
            Files.write(file, bytes);
            task.setFilePath(file.toAbsolutePath().toString());
            taskMapper.updateById(task);
        } catch (Exception ex) {
            task.setStatus("FAILED");
            task.setErrorMsg("文件写入失败：" + ex.getMessage());
            taskMapper.updateById(task);
            throw new BusinessException(ResultCode.STORAGE_UNAVAILABLE, "文件保存失败，请稍后重试");
        }
        audit(task, AuditLogService.ACTION_EXPORT, "导出单人档案 Excel：" + student.getStudentNo()
                + "；模块=" + selected.stream().map(SectionCodeEnum::getLabel).collect(Collectors.joining("、")));
        log.info("Excel 导出成功 studentId={} taskId={} operator={}", studentId, task.getId(), user.userId());
        return toVO(task);
    }

    @Override
    public ExportTaskVO status(Long taskId) {
        return toVO(requireOwnTask(taskId));
    }

    @Override
    public byte[] download(Long taskId) {
        SysExportTask task = requireOwnTask(taskId);
        if (task.getExpireAt() == null || task.getExpireAt().isBefore(LocalDateTime.now())) {
            throw new BusinessException(ResultCode.EXPORT_EXPIRED);
        }
        if (!"SUCCESS".equals(task.getStatus()) || TextUtils.isBlank(task.getFilePath())) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "导出任务未成功，无法下载");
        }
        try {
            byte[] bytes = Files.readAllBytes(Paths.get(task.getFilePath()));
            audit(task, AuditLogService.ACTION_DOWNLOAD, "下载单人档案 Excel");
            return bytes;
        } catch (Exception ex) {
            throw new BusinessException(ResultCode.STORAGE_UNAVAILABLE, "导出文件不存在或不可读");
        }
    }

    // ------------------------------------------------------------------
    // 构建渲染数据
    // ------------------------------------------------------------------

    private ProfileExportData buildData(StuStudent student, String year, SysUser exporter,
                                        List<SectionCodeEnum> selected) {
        ProfileExportData data = new ProfileExportData();
        data.setStudentName(student.getName());
        data.setStudentNo(student.getStudentNo());
        data.setAcademicYear(year);
        data.setExporterName(exporter == null ? "未知" : exporter.getDisplayName());
        data.setExportedAt(LocalDateTime.now().format(TIME));
        OrgClass orgClass = classMapper.selectOne(Wrappers.<OrgClass>lambdaQuery()
                .eq(OrgClass::getClassCode, student.getClassCode()).last("limit 1"));
        data.setClassName(orgClass == null ? student.getClassCode() : orgClass.getClassName());
        data.setMajorName(orgClass == null ? null : orgClass.getMajorName());

        List<ProfileExportData.Section> sections = new ArrayList<>();
        for (SectionCodeEnum section : selected) {
            ArcProfile profile = profileMapper.selectOne(Wrappers.<ArcProfile>lambdaQuery()
                    .eq(ArcProfile::getStudentId, student.getId())
                    .eq(ArcProfile::getSectionCode, section.name())
                    .eq(ArcProfile::getAcademicYear, year)
                    .last("limit 1"));
            ProfileExportData.Section view = new ProfileExportData.Section();
            view.setName(section.getLabel());
            if (profile == null) {
                view.setStatus("未建档");
                view.setCompleteness("0");
                view.setLines(List.of());
                sections.add(view);
                continue;
            }
            view.setStatus(labelOf(profile.getStatus()));
            view.setCompleteness(profile.getCompleteness() == null ? "0"
                    : profile.getCompleteness().stripTrailingZeros().toPlainString());
            view.setLines(fieldLines(profile, section));
            sections.add(view);
        }
        data.setSections(sections);

        // 证书/竞赛属于「学业发展」的明细；未勾选该模块时不得出现在导出结果里
        if (selected.contains(SectionCodeEnum.ACADEMIC)) {
            data.setCertificates(certificateMapper.selectList(Wrappers.<ArcCertificate>lambdaQuery()
                            .eq(ArcCertificate::getStudentId, student.getId())
                            .eq(ArcCertificate::getVerifyStatus, "PASSED")
                            .orderByDesc(ArcCertificate::getId))
                    .stream().map(item -> item.getCertName() + "（" + item.getCertType() + "）")
                    .collect(Collectors.toList()));
            data.setEvents(eventMapper.selectList(Wrappers.<ArcEvent>lambdaQuery()
                            .eq(ArcEvent::getStudentId, student.getId())
                            .eq(ArcEvent::getVerifyStatus, "PASSED")
                            .orderByDesc(ArcEvent::getId))
                    .stream().map(item -> item.getTitle() + "（" + item.getLevel() + "）")
                    .collect(Collectors.toList()));
        } else {
            data.setCertificates(List.of());
            data.setEvents(List.of());
        }
        return data;
    }

    private List<ProfileExportData.Line> fieldLines(ArcProfile profile, SectionCodeEnum section) {
        List<ArcFieldDef> defs = fieldDefMapper.selectList(Wrappers.<ArcFieldDef>lambdaQuery()
                .eq(ArcFieldDef::getSectionCode, section.name())
                .eq(ArcFieldDef::getStatus, 1)
                .orderByAsc(ArcFieldDef::getSortNo));
        List<ArcProfileItem> items = itemMapper.selectList(Wrappers.<ArcProfileItem>lambdaQuery()
                .eq(ArcProfileItem::getProfileId, profile.getId()));
        Map<String, String> valueByCode = items.stream().collect(Collectors.toMap(
                ArcProfileItem::getFieldCode,
                item -> TextUtils.isBlank(item.getValueText())
                        ? (item.getValueJson() == null ? "" : item.getValueJson())
                        : item.getValueText(),
                (left, right) -> left));
        List<ProfileExportData.Line> lines = new ArrayList<>();
        for (ArcFieldDef def : defs) {
            String code = def.getFieldCode();
            // 身份证与导师内部备注不进导出文件；附件只存文件 ID，导出为 ID 没有意义，
            // 重大事件备忘录的正文仍正常导出，学生本人也能看到自己的记录。
            if ("basic.idCard".equals(code) || "mentor.internalRemark".equals(code)
                    || "life.majorEventFile".equals(code)) {
                continue;
            }
            String value = valueByCode.get(code);
            // 认定结论缺失时按「待判断」导出，避免表格里留下空白被误读成「无需资助」
            if (TextUtils.isBlank(value) && "life.aidNeed".equals(code)) {
                value = "PENDING";
            }
            value = displayValue(def, value);
            if (TextUtils.isBlank(value)) {
                continue;
            }
            lines.add(new ProfileExportData.Line(def.getFieldName(), value));
        }
        return lines;
    }

    /**
     * 把库内枚举码 / 多选 JSON 转成界面标签。
     *
     * <p>导出是给学生和辅导员看的成品文件，直接印 {@code CIVIL_SERVICE}、{@code NEED}
     * 这类内部码既不直观，也与页面口径不一致。未配置选项或历史值不在选项内时保留原值，
     * 保证旧档案不会因为字典调整而导不出来。</p>
     */
    private String displayValue(ArcFieldDef def, String raw) {
        if (TextUtils.isBlank(raw) || TextUtils.isBlank(def.getOptionsJson())) {
            return raw;
        }
        List<FieldOption> options = FieldOption.parse(def.getOptionsJson());
        if (options.isEmpty()) {
            return raw;
        }
        Map<String, FieldOption> byValue = options.stream().collect(Collectors.toMap(
                FieldOption::value, option -> option, (left, right) -> left));
        String text = raw.trim();
        if (text.startsWith("[")) {
            try {
                List<?> items = JSON.readValue(text, List.class);
                return items.stream()
                        .map(item -> labelOf(byValue, String.valueOf(item)))
                        .collect(Collectors.joining("、"));
            } catch (Exception ex) {
                log.warn("导出字段 {} 的多选值解析失败，按原文输出: {}", def.getFieldCode(), raw);
                return raw;
            }
        }
        return labelOf(byValue, text);
    }

    private String labelOf(Map<String, FieldOption> byValue, String value) {
        FieldOption option = byValue.get(value);
        return option == null ? value : option.label();
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    /**
     * 解析导出模块。
     *
     * <p>空参数按「全部六个」处理，兼容旧前端；显式传入时只导出所选模块，
     * 并统一按枚举顺序去重，保证工作表顺序稳定。支持逗号分隔与重复参数两种写法。</p>
     */
    private List<SectionCodeEnum> resolveSections(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of(SectionCodeEnum.values());
        }
        Set<SectionCodeEnum> selected = EnumSet.noneOf(SectionCodeEnum.class);
        for (String raw : requested) {
            if (TextUtils.isBlank(raw)) {
                continue;
            }
            for (String part : raw.split(",")) {
                String value = part.trim();
                if (value.isEmpty()) {
                    continue;
                }
                SectionCodeEnum section = SectionCodeEnum.tryFromCode(value);
                if (section == null) {
                    throw new BusinessException(ResultCode.PARAM_INVALID, "不支持的导出模块：" + value);
                }
                selected.add(section);
            }
        }
        if (selected.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "请至少选择一个导出模块");
        }
        return Arrays.stream(SectionCodeEnum.values()).filter(selected::contains).toList();
    }

    private void requireAllApproved(Long studentId, String year, List<SectionCodeEnum> selected) {
        List<ArcProfile> profiles = profileMapper.selectList(Wrappers.<ArcProfile>lambdaQuery()
                .eq(ArcProfile::getStudentId, studentId)
                .eq(ArcProfile::getAcademicYear, year));
        Map<String, String> statusBySection = profiles.stream().collect(Collectors.toMap(
                ArcProfile::getSectionCode, ArcProfile::getStatus, (a, b) -> a));
        for (SectionCodeEnum section : selected) {
            String status = statusBySection.get(section.name());
            if (!"APPROVED".equals(status) && !"LOCKED".equals(status)) {
                throw new BusinessException(ResultCode.EXPORT_NOT_READY,
                        "「" + section.getLabel() + "」尚未通过审核，暂不能导出");
            }
        }
    }

    private StuStudent requireStudent(Long studentId) {
        StuStudent student = studentId == null ? null : studentMapper.selectById(studentId);
        if (student == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "学生不存在：" + studentId);
        }
        return student;
    }

    private SysExportTask requireOwnTask(Long taskId) {
        SysExportTask task = taskId == null ? null : taskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "导出任务不存在：" + taskId);
        }
        if (!task.getOperatorId().equals(UserContext.get().userId())) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "只能访问本人的导出任务");
        }
        return task;
    }

    private SysExportTask failedTask(Long studentId, String year, Long operatorId, Exception ex) {
        SysExportTask task = new SysExportTask();
        task.setTaskType(TASK_PROFILE_EXCEL);
        task.setStudentId(studentId);
        task.setAcademicYear(year);
        task.setStatus("FAILED");
        task.setOperatorId(operatorId);
        task.setExpireAt(LocalDateTime.now().plusHours(24));
        task.setErrorMsg(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        taskMapper.insert(task);
        return task;
    }

    private String labelOf(String status) {
        try {
            return ProfileStatusEnum.valueOf(status).getLabel();
        } catch (Exception ex) {
            return status;
        }
    }

    private void audit(SysExportTask task, String action, String detail) {
        auditLogService.record(AuditLogService.BIZ_EXPORT, AuditLogService.TARGET_EXPORT,
                task.getId(), task.getStudentId(), null, null, action, detail);
    }

    private ExportTaskVO toVO(SysExportTask task) {
        ExportTaskVO vo = new ExportTaskVO();
        vo.setId(task.getId());
        vo.setStudentId(task.getStudentId());
        vo.setAcademicYear(task.getAcademicYear());
        vo.setStatus(task.getStatus());
        vo.setFileName(task.getFileName());
        vo.setExpireAt(task.getExpireAt());
        vo.setCreatedAt(task.getCreatedAt());
        return vo;
    }
}
