package com.college.growth.export.classic.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.SectionCodeEnum;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.mapper.ArcProfileItemMapper;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.security.IdCardCrypto;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.common.util.TextUtils;
import com.college.growth.export.classic.dto.ClassExportDTO;
import com.college.growth.export.classic.service.ClassExportService;
import com.college.growth.export.entity.SysExportTask;
import com.college.growth.export.mapper.SysExportTaskMapper;
import com.college.growth.export.vo.ExportTaskVO;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 班级汇总 Excel。
 *
 * <p>COU 只能导出本班；默认列不含敏感列。选择手机号/身份证号时按用户选择导出完整明文，
 * 页面在导出前二次确认，服务端不再要求管理员审批；每次导出写审计，记录所选列与是否含敏感列。
 * 文件落服务端私有目录，复用 {@code sys_export_task} 的 24 小时下载。</p>
 */
@Service
public class ClassExportServiceImpl implements ClassExportService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Map<String, Column> COLUMNS = new LinkedHashMap<>();

    static {
        COLUMNS.put("studentNo", new Column("studentNo", "学号", false));
        COLUMNS.put("name", new Column("name", "姓名", false));
        COLUMNS.put("className", new Column("className", "班级", false));
        COLUMNS.put("gender", new Column("gender", "性别", false));
        COLUMNS.put("nation", new Column("nation", "民族", false));
        COLUMNS.put("phone", new Column("phone", "手机号", true));
        COLUMNS.put("idCard", new Column("idCard", "身份证号", true));
        COLUMNS.put("completeness", new Column("completeness", "完成度(%)", false));
        COLUMNS.put("basic", new Column("basic", "基本信息", false));
        COLUMNS.put("academic", new Column("academic", "学业发展", false));
        COLUMNS.put("interest", new Column("interest", "兴趣特长", false));
        COLUMNS.put("life", new Column("life", "生活心理", false));
        COLUMNS.put("career", new Column("career", "职业规划", false));
        COLUMNS.put("mentor", new Column("mentor", "导师寄语", false));
    }

    private final OrgClassMapper orgClassMapper;

    private final StuStudentMapper studentMapper;

    private final ArcProfileMapper profileMapper;

    private final ArcProfileItemMapper itemMapper;

    private final SysExportTaskMapper taskMapper;

    private final SysUserMapper userMapper;

    private final AuditLogService auditLogService;

    private final Path exportDir;

    public ClassExportServiceImpl(OrgClassMapper orgClassMapper, StuStudentMapper studentMapper,
                                  ArcProfileMapper profileMapper, ArcProfileItemMapper itemMapper,
                                  SysExportTaskMapper taskMapper, SysUserMapper userMapper,
                                  AuditLogService auditLogService,
                                  @Value("${growth.export.dir:}") String exportDir) {
        this.orgClassMapper = orgClassMapper;
        this.studentMapper = studentMapper;
        this.profileMapper = profileMapper;
        this.itemMapper = itemMapper;
        this.taskMapper = taskMapper;
        this.userMapper = userMapper;
        this.auditLogService = auditLogService;
        String dir = TextUtils.isBlank(exportDir)
                ? System.getProperty("java.io.tmpdir") + File.separator + "student-growth-export"
                : exportDir;
        this.exportDir = Paths.get(dir);
    }

    @Override
    public ExportTaskVO create(ClassExportDTO dto) {
        CurrentUser user = requireCounselor();
        OrgClass orgClass = requireClass(dto.getClassCode(), user);
        String year = AcademicYearUtils.resolve(dto.getAcademicYear());
        List<Column> columns = resolveColumns(dto.getColumns());
        boolean sensitive = columns.stream().anyMatch(column -> column.sensitive);

        List<StuStudent> students = studentMapper.selectList(Wrappers.<StuStudent>lambdaQuery()
                .eq(StuStudent::getClassCode, orgClass.getClassCode())
                .eq(StuStudent::getStatus, 1)
                .orderByAsc(StuStudent::getStudentNo));
        Map<Long, Map<String, ArcProfile>> profiles = profilesOf(students, year);
        Map<Long, String> phones = phonesOf(profiles);
        byte[] bytes = workbook(orgClass, year, students, profiles, phones, columns, user, sensitive);

        SysExportTask task = new SysExportTask();
        task.setTaskType("CLASS_EXCEL");
        task.setStudentId(0L);
        task.setAcademicYear(year);
        task.setStatus("SUCCESS");
        task.setOperatorId(user.userId());
        task.setExpireAt(LocalDateTime.now().plusHours(24));
        task.setFileName("class-" + orgClass.getClassCode() + ".xlsx");
        taskMapper.insert(task);
        try {
            Files.createDirectories(exportDir);
            Path file = exportDir.resolve("class-" + task.getId() + ".xlsx");
            Files.write(file, bytes);
            task.setFilePath(file.toAbsolutePath().toString());
            taskMapper.updateById(task);
        } catch (Exception ex) {
            task.setStatus("FAILED");
            task.setErrorMsg("文件写入失败：" + ex.getMessage());
            taskMapper.updateById(task);
            throw new BusinessException(ResultCode.STORAGE_UNAVAILABLE, "文件保存失败");
        }
        auditLogService.record(AuditLogService.BIZ_EXPORT, AuditLogService.TARGET_EXPORT, task.getId(),
                null, null, null, AuditLogService.ACTION_EXPORT,
                "导出班级 Excel：" + orgClass.getClassCode()
                        + "；列=" + columns.stream().map(Column::key).collect(Collectors.joining(","))
                        + "；敏感列=" + (sensitive ? "是" : "否"));
        return toTaskVO(task);
    }

    private byte[] workbook(OrgClass orgClass, String year, List<StuStudent> students,
                            Map<Long, Map<String, ArcProfile>> profiles, Map<Long, String> phones,
                            List<Column> columns, CurrentUser user, boolean sensitive) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("班级汇总");
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            Row header = sheet.createRow(0);
            for (int i = 0; i < columns.size(); i++) {
                header.createCell(i).setCellValue(columns.get(i).label);
                header.getCell(i).setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 18 * 256);
            }
            int rowIndex = 1;
            for (StuStudent student : students) {
                Row row = sheet.createRow(rowIndex++);
                Map<String, ArcProfile> sectionMap = profiles.getOrDefault(student.getId(), Map.of());
                for (int i = 0; i < columns.size(); i++) {
                    row.createCell(i).setCellValue(value(columns.get(i).key, student, orgClass,
                            sectionMap, phones.get(student.getId()), sensitive));
                }
            }
            int footer = rowIndex + 1;
            sheet.createRow(footer).createCell(0).setCellValue(
                    "仅供内部使用；导出人：" + displayName(user.userId()) + "；导出时间：" + LocalDateTime.now().format(TIME)
                            + (sensitive ? "；含手机号/身份证号等敏感列" : ""));
            sheet.createRow(footer + 1).createCell(0).setCellValue("班级：" + orgClass.getClassName() + "；学年：" + year);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.SYSTEM_ERROR, "班级 Excel 生成失败");
        }
    }

    private String value(String key, StuStudent student, OrgClass orgClass,
                         Map<String, ArcProfile> profiles, String phone, boolean fullSensitive) {
        return switch (key) {
            case "studentNo" -> student.getStudentNo();
            case "name" -> student.getName();
            case "className" -> orgClass.getClassName();
            case "gender" -> student.getGender();
            case "nation" -> student.getNation();
            case "phone" -> fullSensitive ? nullSafe(phone) : maskPhone(phone);
            case "idCard" -> fullSensitive
                    ? nullSafe(IdCardCrypto.plain(student.getIdCard(), student.getIdCardCipher()))
                    : maskIdCard(IdCardCrypto.plain(student.getIdCard(), student.getIdCardCipher()));
            case "completeness" -> averageCompleteness(profiles);
            default -> sectionStatus(profiles, key);
        };
    }

    private String averageCompleteness(Map<String, ArcProfile> profiles) {
        double sum = 0;
        int count = 0;
        for (ArcProfile profile : profiles.values()) {
            if (profile.getCompleteness() != null) {
                sum += profile.getCompleteness().doubleValue();
                count++;
            }
        }
        return count == 0 ? "0" : String.format("%.1f", sum / count);
    }

    private String sectionStatus(Map<String, ArcProfile> profiles, String key) {
        ArcProfile profile = profiles.get(key.toUpperCase());
        if (profile == null) {
            return "未建档";
        }
        try {
            return ProfileStatusEnum.valueOf(profile.getStatus()).getLabel();
        } catch (Exception ex) {
            return profile.getStatus();
        }
    }

    private Map<Long, Map<String, ArcProfile>> profilesOf(List<StuStudent> students, String year) {
        if (students.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = students.stream().map(StuStudent::getId).collect(Collectors.toSet());
        return profileMapper.selectList(Wrappers.<ArcProfile>lambdaQuery()
                        .in(ArcProfile::getStudentId, ids)
                        .eq(ArcProfile::getAcademicYear, year))
                .stream().collect(Collectors.groupingBy(ArcProfile::getStudentId,
                        Collectors.toMap(ArcProfile::getSectionCode, profile -> profile, (a, b) -> a)));
    }

    private Map<Long, String> phonesOf(Map<Long, Map<String, ArcProfile>> profiles) {
        List<Long> profileIds = profiles.values().stream()
                .map(map -> map.get(SectionCodeEnum.BASIC.name()))
                .filter(java.util.Objects::nonNull)
                .map(ArcProfile::getId).toList();
        if (profileIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> byProfile = itemMapper.selectList(Wrappers.<ArcProfileItem>lambdaQuery()
                        .in(ArcProfileItem::getProfileId, profileIds)
                        .eq(ArcProfileItem::getFieldCode, "basic.phone"))
                .stream().collect(Collectors.toMap(ArcProfileItem::getProfileId,
                        item -> item.getValueText() == null ? "" : item.getValueText(), (a, b) -> a));
        Map<Long, String> result = new LinkedHashMap<>();
        profiles.forEach((studentId, sections) -> {
            ArcProfile basic = sections.get(SectionCodeEnum.BASIC.name());
            if (basic != null && byProfile.containsKey(basic.getId())) {
                result.put(studentId, byProfile.get(basic.getId()));
            }
        });
        return result;
    }

    private List<Column> resolveColumns(List<String> requested) {
        List<String> keys = requested == null || requested.isEmpty()
                ? COLUMNS.keySet().stream().filter(key -> !COLUMNS.get(key).sensitive).toList()
                : requested;
        List<Column> result = new ArrayList<>();
        for (String key : keys) {
            Column column = COLUMNS.get(key);
            if (column == null) {
                throw new BusinessException(ResultCode.PARAM_INVALID, "不支持的导出列：" + key);
            }
            result.add(column);
        }
        return result;
    }

    private OrgClass requireClass(String classCode, CurrentUser user) {
        OrgClass orgClass = orgClassMapper.selectOne(Wrappers.<OrgClass>lambdaQuery()
                .eq(OrgClass::getClassCode, classCode)
                .eq(OrgClass::getStatus, 1)
                .last("limit 1"));
        if (orgClass == null || !user.userId().equals(orgClass.getCounselorUserId())) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "只能导出本人带班班级");
        }
        return orgClass;
    }

    private CurrentUser requireCounselor() {
        CurrentUser user = UserContext.get();
        if (user == null || user.role() != UserRoleEnum.COU) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED, "仅辅导员可导出班级 Excel");
        }
        return user;
    }

    private String displayName(Long userId) {
        SysUser user = userMapper.selectById(userId);
        return user == null ? String.valueOf(userId) : (user.getDisplayName() == null ? user.getUsername() : user.getDisplayName());
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private String maskPhone(String phone) {
        if (TextUtils.isBlank(phone) || phone.length() < 7) {
            return phone == null ? "" : phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private String maskIdCard(String idCard) {
        if (TextUtils.isBlank(idCard) || idCard.length() < 10) {
            return idCard == null ? "" : idCard;
        }
        return idCard.substring(0, 6) + "********" + idCard.substring(idCard.length() - 4);
    }

    private ExportTaskVO toTaskVO(SysExportTask task) {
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

    private record Column(String key, String label, boolean sensitive) {
    }
}
