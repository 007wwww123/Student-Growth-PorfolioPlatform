package com.college.growth.importer.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.auth.service.PasswordHasher;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.SectionCodeEnum;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.org.entity.OrgClass;
import com.college.growth.common.org.mapper.OrgClassMapper;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.profile.service.ProfileMaterializeService;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.security.IdCardCrypto;
import com.college.growth.common.student.entity.StuStudent;
import com.college.growth.common.student.mapper.StuStudentMapper;
import com.college.growth.common.student.service.StudentIdCardChecker;
import com.college.growth.common.util.TextUtils;
import com.college.growth.importer.entity.SysImportTask;
import com.college.growth.importer.mapper.SysImportTaskMapper;
import com.college.growth.importer.service.StudentImportParser;
import com.college.growth.importer.service.StudentImportParser.ParseResult;
import com.college.growth.importer.service.StudentImportParser.StudentRow;
import com.college.growth.importer.service.StudentImportService;
import com.college.growth.importer.vo.ImportClassSummaryVO;
import com.college.growth.importer.vo.ImportPreviewVO;
import com.college.growth.importer.vo.ImportResultVO;
import com.college.growth.importer.vo.ImportRowVO;
import com.college.growth.importer.vo.ImportTaskVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 学生批量导入实现。
 *
 * <p>部分成功策略：合法行入库，非法行进回执；每行一个事务，避免
 * 「学生写进去、账号没建出来」的半行数据。</p>
 *
 * <p>可导入范围以「可查看范围」为界：辅导员只导本人带班，管理员（role=ADMIN）导全部启用班级。
 * 系统管理位（sysAdmin）只加系统能力，不扩大业务数据范围，因此它不改变导入范围——
 * 否则会出现「导入成功、打开却 403」的组合。</p>
 */
@Service
public class StudentImportServiceImpl implements StudentImportService {

    private static final Logger log = LoggerFactory.getLogger(StudentImportServiceImpl.class);

    private static final String TASK_STUDENT = "STUDENT";

    /** 存放可选班级编码的隐藏 sheet 与对应的命名区域（供数据验证引用）。 */
    private static final String CLASS_SHEET = "班级清单";

    private static final String CLASS_RANGE = "IMPORT_CLASS_CODES";

    private static final String STATUS_SUCCESS = "SUCCESS";

    private static final String STATUS_PARTIAL = "PARTIAL";

    private static final String STATUS_FAILED = "FAILED";

    /** 预览返回的非法行上限：要能把越界错误看全，又不能把整份文件塞进响应。 */
    private static final int PREVIEW_ERROR_LIMIT = 200;

    private final StudentImportParser parser;

    private final StuStudentMapper studentMapper;

    private final StudentIdCardChecker idCardChecker;

    private final SysUserMapper userMapper;

    private final OrgClassMapper classMapper;

    private final ArcProfileMapper profileMapper;

    private final SysImportTaskMapper taskMapper;

    private final PasswordHasher passwordHasher;

    private final AuditLogService auditLogService;

    private final FieldDefService fieldDefService;

    private final ProfileMaterializeService profileMaterializeService;

    private final ObjectMapper objectMapper;

    private final TransactionTemplate transactionTemplate;

    public StudentImportServiceImpl(StudentImportParser parser, StuStudentMapper studentMapper,
                                    StudentIdCardChecker idCardChecker,
                                    SysUserMapper userMapper, OrgClassMapper classMapper,
                                    ArcProfileMapper profileMapper, SysImportTaskMapper taskMapper,
                                    PasswordHasher passwordHasher, AuditLogService auditLogService,
                                    FieldDefService fieldDefService,
                                    ProfileMaterializeService profileMaterializeService,
                                    ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.parser = parser;
        this.studentMapper = studentMapper;
        this.idCardChecker = idCardChecker;
        this.userMapper = userMapper;
        this.classMapper = classMapper;
        this.profileMapper = profileMapper;
        this.taskMapper = taskMapper;
        this.passwordHasher = passwordHasher;
        this.auditLogService = auditLogService;
        this.fieldDefService = fieldDefService;
        this.profileMaterializeService = profileMaterializeService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public byte[] template() {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("学生导入");
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            Row header = sheet.createRow(0);
            for (int i = 0; i < StudentImportParser.HEADERS.size(); i++) {
                var cell = header.createCell(i);
                cell.setCellValue(StudentImportParser.HEADERS.get(i));
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 18 * 256);
            }
            // 班级编码列做成下拉：选项来自当前登录者可导入的班级，避免手填错码。
            // 用隐藏 sheet + 命名区域而不是内联列表，因为 Excel 内联公式长度上限 255 字符。
            List<OrgClass> classes = importableClasses();
            int classColumn = StudentImportParser.HEADERS.indexOf("班级编码");
            if (!classes.isEmpty() && classColumn >= 0) {
                installClassDropDown(workbook, sheet, classes, classColumn);
            }
            Sheet tips = workbook.createSheet("填写说明");
            List<String> lines = new ArrayList<>(List.of(
                    "1. 仅支持 .xlsx；表头列名与顺序不可调整。",
                    "2. 学号为 8-12 位数字；身份证号 18 位且校验位正确。",
                    "3. 班级编码是下拉选择，只能选当前账号可导入的班级；不要手工输入。",
                    "4. 初始密码为身份证号后六位，首次登录必须修改；不改密无法使用其他功能。",
                    "5. 合法行入库，非法行进入回执；同一文件内学号/身份证号不可重复，已在校学生不能重复导入。"));
            if (classes.isEmpty()) {
                lines.add("6. 当前账号没有可导入的班级，请先在班级台账中绑定或启用班级后再下载模板。");
            } else {
                lines.add("6. 本模板可选班级：" + classes.stream()
                        .map(item -> item.getClassCode() + "（" + nullSafe(item.getClassName()) + "）")
                        .limit(50)
                        .collect(Collectors.joining("、")));
            }
            for (int i = 0; i < lines.size(); i++) {
                tips.createRow(i).createCell(0).setCellValue(lines.get(i));
            }
            tips.setColumnWidth(0, 100 * 256);
            workbook.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new BusinessException(ResultCode.IMPORT_TEMPLATE_INVALID, "模板生成失败");
        }
    }

    /** 当前账号可导入的班级：管理员为全部启用班级，其余角色仅本人带班。 */
    private List<OrgClass> importableClasses() {
        CurrentUser user = UserContext.get();
        if (user == null) {
            return List.of();
        }
        var query = Wrappers.<OrgClass>lambdaQuery()
                .eq(OrgClass::getStatus, 1)
                .orderByAsc(OrgClass::getClassCode);
        if (!canImportAnyClass(user)) {
            query.eq(OrgClass::getCounselorUserId, user.userId());
        }
        return classMapper.selectList(query);
    }

    /**
     * 是否可导入全部启用班级。
     *
     * <p>只认基础角色 ADMIN：数据范围由角色决定，系统管理位不参与（见 {@link CurrentUser} 类注释）。
     * 这里刻意不用 {@code canManageSystem()}——那正是「持位辅导员跨班导入后必然 403」的成因。</p>
     */
    private static boolean canImportAnyClass(CurrentUser user) {
        return user != null && user.role() == UserRoleEnum.ADMIN;
    }

    /** 该班级是否在导入范围内：管理员不限；辅导员仅本人带班；其他角色一律不行。 */
    private static boolean inImportScope(CurrentUser user, OrgClass orgClass) {
        if (user == null || orgClass == null) {
            return false;
        }
        if (canImportAnyClass(user)) {
            return true;
        }
        return user.role() == UserRoleEnum.COU
                && orgClass.getCounselorUserId() != null
                && orgClass.getCounselorUserId().equals(user.userId());
    }

    /** 把班级编码写入隐藏 sheet，并以命名区域挂到「班级编码」列 2..2001 行的下拉上。 */
    private void installClassDropDown(XSSFWorkbook workbook, Sheet sheet, List<OrgClass> classes,
                                      int classColumn) {
        Sheet classSheet = workbook.createSheet(CLASS_SHEET);
        for (int i = 0; i < classes.size(); i++) {
            Row row = classSheet.createRow(i);
            row.createCell(0).setCellValue(classes.get(i).getClassCode());
            row.createCell(1).setCellValue(nullSafe(classes.get(i).getClassName()));
        }
        Name range = workbook.createName();
        range.setNameName(CLASS_RANGE);
        range.setRefersToFormula("'" + CLASS_SHEET + "'!$A$1:$A$" + classes.size());
        workbook.setSheetHidden(workbook.getSheetIndex(classSheet), true);

        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createFormulaListConstraint(CLASS_RANGE);
        CellRangeAddressList addresses = new CellRangeAddressList(1,
                StudentImportParser.MAX_ROWS, classColumn, classColumn);
        DataValidation validation = helper.createValidation(constraint, addresses);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("班级编码", "请从下拉列表中选择你负责的班级编码");
        validation.setShowPromptBox(true);
        validation.createPromptBox("班级编码", "下拉列表来自当前账号可导入的班级");
        sheet.addValidationData(validation);
    }

    @Override
    public ImportPreviewVO preview(MultipartFile file) {
        ParseResult parsed = parser.parse(file);
        List<RowCheck> checks = validate(parsed.getRows());
        int valid = (int) checks.stream().filter(check -> check.errors.isEmpty()).count();
        CurrentUser user = UserContext.get();
        List<OrgClass> importable = importableClasses();
        ImportPreviewVO vo = new ImportPreviewVO();
        vo.setFileName(file.getOriginalFilename());
        vo.setHeaders(parsed.getHeaders());
        vo.setExpectedHeaders(StudentImportParser.HEADERS);
        vo.setHeaderValid(true);
        vo.setTotalRows(checks.size());
        vo.setValidRows(valid);
        vo.setInvalidRows(checks.size() - valid);
        vo.setAllClasses(canImportAnyClass(user));
        vo.setScopeDescription(scopeDescription(user, importable));
        vo.setClassSummary(classSummary(checks, user, importable));
        vo.setRows(checks.stream().limit(20).map(this::toVO).collect(Collectors.toList()));
        // 非法行必须全量给到页面：只给前 20 行时，第 21 行以后的越界错误在预览里根本看不见。
        List<ImportRowVO> invalid = checks.stream()
                .filter(check -> !check.errors.isEmpty())
                .map(this::toVO)
                .collect(Collectors.toList());
        vo.setErrors(invalid.stream().limit(PREVIEW_ERROR_LIMIT).collect(Collectors.toList()));
        vo.setErrorsTruncated(invalid.size() > PREVIEW_ERROR_LIMIT);
        return vo;
    }

    /** 范围说明：管理员是全部班级，辅导员列出本班编码，其他角色直接说清不能导入。 */
    private String scopeDescription(CurrentUser user, List<OrgClass> importable) {
        if (canImportAnyClass(user)) {
            return "全部启用班级";
        }
        if (user != null && user.role() == UserRoleEnum.COU) {
            return importable.isEmpty()
                    ? "尚未绑定班级"
                    : "本班：" + importable.stream().map(OrgClass::getClassCode)
                            .collect(Collectors.joining("、"));
        }
        return "当前角色不能导入学生";
    }

    /**
     * 按班级汇总文件里的行数。
     *
     * <p>文件里的班级可能不在可导入范围内（正是要被拦下的情况），所以先按可导入班级回查，
     * 再用一次批量查询补齐班级名与负责人，避免逐行查库。</p>
     */
    private List<ImportClassSummaryVO> classSummary(List<RowCheck> checks, CurrentUser user,
                                                    List<OrgClass> importable) {
        Map<String, OrgClass> byCode = new HashMap<>();
        for (OrgClass item : importable) {
            byCode.put(item.getClassCode(), item);
        }
        LinkedHashSet<String> codes = checks.stream().map(check -> check.row.getClassCode())
                .filter(code -> !TextUtils.isBlank(code))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<String> missing = codes.stream().filter(code -> !byCode.containsKey(code))
                .collect(Collectors.toList());
        if (!missing.isEmpty()) {
            classMapper.selectList(Wrappers.<OrgClass>lambdaQuery()
                            .in(OrgClass::getClassCode, missing))
                    .forEach(item -> byCode.putIfAbsent(item.getClassCode(), item));
        }
        Map<Long, String> counselorNames = counselorNames(new ArrayList<>(byCode.values()));
        List<ImportClassSummaryVO> summary = new ArrayList<>();
        for (String code : codes) {
            OrgClass orgClass = byCode.get(code);
            ImportClassSummaryVO item = new ImportClassSummaryVO();
            item.setClassCode(code);
            item.setClassName(orgClass == null ? null : orgClass.getClassName());
            item.setCounselorName(orgClass == null ? null : counselorNames.get(orgClass.getCounselorUserId()));
            item.setRows((int) checks.stream()
                    .filter(check -> code.equals(check.row.getClassCode())).count());
            item.setValidRows((int) checks.stream()
                    .filter(check -> code.equals(check.row.getClassCode()) && check.errors.isEmpty()).count());
            item.setInScope(inImportScope(user, orgClass));
            summary.add(item);
        }
        return summary;
    }

    /** 班级负责人姓名：一次 selectBatchIds 取回，避免每个班级一次查询。 */
    private Map<Long, String> counselorNames(List<OrgClass> classes) {
        Set<Long> ids = classes.stream().map(OrgClass::getCounselorUserId)
                .filter(id -> id != null).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, item -> nullSafe(item.getDisplayName()),
                        (left, right) -> left));
    }

    @Override
    public ImportResultVO execute(MultipartFile file) {
        ParseResult parsed = parser.parse(file);
        List<RowCheck> checks = validate(parsed.getRows());
        List<ImportRowVO> failures = new ArrayList<>();
        // 字段定义是静态配置：整份文件复用一份缓存，避免每行每人重复查 6 次。
        Map<String, List<ArcFieldDef>> defsBySection = new HashMap<>();
        int success = 0;
        for (RowCheck check : checks) {
            if (!check.errors.isEmpty()) {
                failures.add(toVO(check));
                continue;
            }
            try {
                transactionTemplate.executeWithoutResult(status ->
                        insertRow(check.row, defsBySection));
                success++;
            } catch (Exception ex) {
                // 回执要能分辨「唯一键冲突」和「写入异常」。唯一索引名只用于匹配，
                // 绝不把 MySQL 原文拼进回执：它既看不懂，又会泄露表名/索引名。
                String reason;
                if (ex instanceof DuplicateKeyException duplicate) {
                    reason = duplicateKeyMessage(duplicateKeyName(duplicate));
                } else if (ex instanceof MaterializeFailure failure) {
                    reason = failure.getMessage();
                } else {
                    reason = safeFailureMessage(ex);
                }
                check.errors.add("入库失败：" + reason);
                failures.add(toVO(check));
                log.warn("导入行失败 row={} studentNo={} reason={}",
                        check.row.getRowNo(), check.row.getStudentNo(), reason);
            }
        }
        int failed = checks.size() - success;
        // 任务记下这批学生进了哪些班：跨班导入事后能按班级回查，也是「谁导的、进了哪」的唯一留痕。
        String classCodes = checks.stream().map(check -> check.row.getClassCode())
                .filter(code -> !TextUtils.isBlank(code))
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .stream().collect(Collectors.joining(","));
        SysImportTask task = new SysImportTask();
        task.setTaskType(TASK_STUDENT);
        task.setFileName(file.getOriginalFilename());
        task.setClassCodes(classCodes.isEmpty() ? null : classCodes);
        task.setTotalRows(checks.size());
        task.setSuccessRows(success);
        task.setFailedRows(failed);
        task.setStatus(failed == 0 ? STATUS_SUCCESS : success == 0 ? STATUS_FAILED : STATUS_PARTIAL);
        task.setOperatorId(UserContext.get().userId());
        try {
            task.setErrorJson(failures.isEmpty() ? null : objectMapper.writeValueAsString(failures));
        } catch (Exception ex) {
            task.setErrorJson(null);
        }
        taskMapper.insert(task);

        ImportResultVO result = new ImportResultVO();
        result.setTaskId(task.getId());
        result.setTotalRows(checks.size());
        result.setSuccessRows(success);
        result.setFailedRows(failed);
        result.setStatus(task.getStatus());
        result.setClassCodes(task.getClassCodes());
        result.setErrors(failures.stream().limit(20).collect(Collectors.toList()));
        log.info("学生导入完成 file={} total={} success={} failed={} taskId={}",
                file.getOriginalFilename(), checks.size(), success, failed, task.getId());
        return result;
    }

    @Override
    public List<ImportTaskVO> tasks() {
        return taskMapper.selectList(Wrappers.<SysImportTask>lambdaQuery()
                        .eq(SysImportTask::getTaskType, TASK_STUDENT)
                        .orderByDesc(SysImportTask::getId)
                        .last("limit 20"))
                .stream().map(this::toVO).collect(Collectors.toList());
    }

    @Override
    public byte[] receipt(Long taskId) {
        SysImportTask task = taskId == null ? null : taskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "导入任务不存在：" + taskId);
        }
        List<ImportRowVO> errors = new ArrayList<>();
        if (!TextUtils.isBlank(task.getErrorJson())) {
            try {
                errors = objectMapper.readValue(task.getErrorJson(), new TypeReference<List<ImportRowVO>>() {
                });
            } catch (Exception ex) {
                log.warn("导入回执解析失败 taskId={}", taskId, ex);
            }
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("错误回执");
            Row header = sheet.createRow(0);
            String[] columns = {"行号", "学号", "姓名", "错误原因"};
            for (int i = 0; i < columns.length; i++) {
                header.createCell(i).setCellValue(columns[i]);
                sheet.setColumnWidth(i, (i == 3 ? 60 : 18) * 256);
            }
            int rowIndex = 1;
            for (ImportRowVO error : errors) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(error.getRowNo());
                row.createCell(1).setCellValue(nullSafe(error.getStudentNo()));
                row.createCell(2).setCellValue(nullSafe(error.getName()));
                row.createCell(3).setCellValue(String.join("；", error.getErrors()));
            }
            if (errors.isEmpty()) {
                sheet.createRow(1).createCell(0).setCellValue("无错误");
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new BusinessException(ResultCode.SYSTEM_ERROR, "回执生成失败");
        }
    }

    // ------------------------------------------------------------------
    // 校验
    // ------------------------------------------------------------------

    private List<RowCheck> validate(List<StudentRow> rows) {
        Set<String> classCodes = rows.stream().map(StudentRow::getClassCode)
                .filter(code -> !TextUtils.isBlank(code)).collect(Collectors.toSet());
        Map<String, OrgClass> classes = classCodes.isEmpty() ? Map.of()
                : classMapper.selectList(Wrappers.<OrgClass>lambdaQuery()
                        .in(OrgClass::getClassCode, classCodes))
                .stream().collect(Collectors.toMap(OrgClass::getClassCode, item -> item, (a, b) -> a));

        Set<String> studentNos = rows.stream().map(StudentRow::getStudentNo)
                .filter(no -> !TextUtils.isBlank(no)).collect(Collectors.toSet());
        Map<String, StuStudent> existingByNo = studentNos.isEmpty() ? Map.of()
                : studentMapper.selectList(Wrappers.<StuStudent>lambdaQuery()
                        .in(StuStudent::getStudentNo, studentNos))
                .stream().collect(Collectors.toMap(StuStudent::getStudentNo, item -> item, (a, b) -> a));
        Set<String> idCards = rows.stream().map(StudentRow::getIdCard)
                .filter(card -> !TextUtils.isBlank(card)).collect(Collectors.toSet());
        // 明文列在迁移后恒为 NULL，查重必须走 id_card_hash，且要同时匹配
        // 「原始值哈希」和「规范化哈希」两种历史口径。
        Map<String, StuStudent> idCardConflicts = idCardChecker.findConflicts(idCards);
        Set<String> existingUsernames = studentNos.isEmpty() ? Set.of()
                : userMapper.selectList(Wrappers.<SysUser>lambdaQuery()
                        .in(SysUser::getUsername, studentNos))
                .stream().map(SysUser::getUsername).collect(Collectors.toSet());

        CurrentUser user = UserContext.get();
        Set<String> seenNos = new HashSet<>();
        // 规范化卡号 → 首次出现的行号，用于「文件内重复」时指明和哪一行撞了。
        Map<String, Integer> firstRowOfCard = new HashMap<>();
        List<RowCheck> checks = new ArrayList<>();
        for (StudentRow row : rows) {
            RowCheck check = new RowCheck(row);
            if (TextUtils.isBlank(row.getStudentNo())) {
                check.errors.add("学号不能为空");
            } else if (!row.getStudentNo().matches("\\d{8,12}")) {
                check.errors.add("学号为 8-12 位数字");
            } else if (!seenNos.add(row.getStudentNo())) {
                check.errors.add("学号在文件中重复");
            } else if (existingByNo.containsKey(row.getStudentNo())) {
                check.errors.add("学号已存在");
            }
            if (TextUtils.isBlank(row.getName())) {
                check.errors.add("姓名不能为空");
            } else if (row.getName().length() > 64) {
                check.errors.add("姓名不能超过 64 字");
            }
            String gender = normalizeGender(row.getGender());
            if (gender == null) {
                check.errors.add("性别只能是 M/F（或男/女）");
            } else {
                row.setGender(gender);
            }
            if (TextUtils.isBlank(row.getIdCard())) {
                check.errors.add("身份证号不能为空");
            } else if (!isValidIdCard(row.getIdCard())) {
                check.errors.add("身份证号校验位不正确");
            } else {
                String idCard = IdCardCrypto.normalize(row.getIdCard());
                Integer firstRow = firstRowOfCard.putIfAbsent(idCard, row.getRowNo());
                StuStudent conflict = firstRow == null ? idCardConflicts.get(idCard) : null;
                if (firstRow != null) {
                    check.errors.add("身份证号在文件中重复（与第 " + firstRow + " 行相同）");
                } else if (conflict != null) {
                    check.errors.add(describeIdCardConflict(conflict, user));
                }
            }
            if (TextUtils.isBlank(row.getClassCode())) {
                check.errors.add("班级编码不能为空");
            } else {
                OrgClass orgClass = classes.get(row.getClassCode());
                if (orgClass == null || orgClass.getStatus() == null || orgClass.getStatus() != 1) {
                    check.errors.add("班级不存在或已停用");
                } else if (!inImportScope(user, orgClass)) {
                    check.errors.add(user.role() == UserRoleEnum.COU
                            ? "只能导入本班学生（" + nullSafe(orgClass.getClassCode()) + " 不是你负责的班级）"
                            : "当前角色不能导入学生");
                }
            }
            if (TextUtils.isBlank(row.getEnrollmentYear())) {
                check.errors.add("入学年份不能为空");
            } else {
                try {
                    int year = Integer.parseInt(row.getEnrollmentYear());
                    if (year < 2000 || year > 2100) {
                        check.errors.add("入学年份应为四位年份");
                    }
                } catch (NumberFormatException ex) {
                    // 常见于 Excel 把年份写成 2024.0
                    String value = row.getEnrollmentYear();
                    boolean numeric = value.matches("\\d{4}\\.0");
                    if (numeric) {
                        row.setEnrollmentYear(value.substring(0, 4));
                    } else {
                        check.errors.add("入学年份应为四位年份");
                    }
                }
            }
            if (existingUsernames.contains(row.getStudentNo())) {
                check.errors.add("登录名已存在");
            }
            checks.add(check);
        }
        return checks;
    }

    private String normalizeGender(String raw) {
        if ("M".equalsIgnoreCase(raw) || "男".equals(raw)) {
            return "M";
        }
        if ("F".equalsIgnoreCase(raw) || "女".equals(raw)) {
            return "F";
        }
        return null;
    }

    /** GB 11643 校验位。 */
    private boolean isValidIdCard(String idCard) {
        if (!idCard.matches("\\d{17}[\\dXx]")) {
            return false;
        }
        int[] weights = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
        char[] codes = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (idCard.charAt(i) - '0') * weights[i];
        }
        char expected = codes[sum % 11];
        return Character.toUpperCase(idCard.charAt(17)) == expected;
    }

    private void insertRow(StudentRow row, Map<String, List<ArcFieldDef>> defsBySection) {
        long studentId = IdWorker.getId();
        // 加密、哈希、初始密码都从规范化卡号派生：同一个人的身份证只允许有一种写法。
        String idCard = IdCardCrypto.normalize(row.getIdCard());
        StuStudent student = new StuStudent();
        student.setId(studentId);
        student.setStudentNo(row.getStudentNo());
        student.setName(row.getName());
        student.setGender(row.getGender());
        student.setNation(TextUtils.isBlank(row.getNation()) ? null : row.getNation());
        student.setIdCard(null);
        student.setIdCardCipher(IdCardCrypto.encrypt(idCard));
        student.setIdCardHash(IdCardCrypto.hash(idCard));
        student.setNativePlace(TextUtils.isBlank(row.getNativePlace()) ? null : row.getNativePlace());
        student.setClassCode(row.getClassCode());
        student.setEnrollmentYear(Integer.parseInt(row.getEnrollmentYear()));
        student.setStatus(1);
        student.setSyncSource("MANUAL");
        studentMapper.insert(student);

        SysUser user = new SysUser();
        user.setId(studentId);
        user.setUsername(row.getStudentNo());
        user.setDisplayName(row.getName());
        user.setRole(UserRoleEnum.STU.name());
        user.setStudentId(studentId);
        user.setPasswordHash(passwordHasher.hash(idCard.substring(idCard.length() - 6)));
        user.setStatus(1);
        user.setTempGrant(0);
        // 初始密码是身份证后六位，属于可推导的口令：必须首次登录改密，
        // 否则「知道学号就能算出密码」，与开通账号/重置密码的口径也不一致。
        user.setMustChangePassword(1);
        userMapper.insert(user);

        int materialized = 0;
        for (SectionCodeEnum section : SectionCodeEnum.values()) {
            ArcProfile profile = new ArcProfile();
            profile.setStudentId(studentId);
            profile.setAcademicYear(academicYearOf(row.getEnrollmentYear()));
            profile.setSectionCode(section.name());
            profile.setStatus(ProfileStatusEnum.DRAFT.name());
            profile.setCompleted(false);
            profile.setCompleteness(BigDecimal.ZERO);
            profile.setSubmitCount(0);
            profile.setWithdrawCount(0);
            profile.setVersion(0);
            profileMapper.insert(profile);
            // 建壳之后立刻把主数据里的 SIS 字段物化进来，否则学生首次打开基本信息是空白，
            // 完成度恒为 0、提交被「请退回补填」拦下。物化与建档在同一事务内，失败整行回滚。
            try {
                materialized += profileMaterializeService.materialize(profile,
                        defsBySection.computeIfAbsent(section.name(), fieldDefService::listActive));
            } catch (RuntimeException ex) {
                // 回执里必须能分清「主数据/完成度写不进去」和「学号重复」：
                // 都只显示最底层原因时，排查会被误导成数据重复。
                throw new MaterializeFailure("基础字段物化失败：" + safeFailureMessage(ex), ex);
            }
        }
        auditLogService.record(AuditLogService.BIZ_IMPORT, AuditLogService.TARGET_STUDENT,
                studentId, studentId, null, null, AuditLogService.ACTION_IMPORT,
                "导入学生：" + row.getStudentNo() + "（" + row.getName() + "）"
                        + (materialized > 0 ? "，物化基础字段 " + materialized + " 项" : ""));
    }

    /** 导入学生默认建档学年：当前学年（与批量建档口径一致）。 */
    private String academicYearOf(String enrollmentYear) {
        return com.college.growth.common.util.AcademicYearUtils.current();
    }

    private ImportRowVO toVO(RowCheck check) {
        ImportRowVO vo = new ImportRowVO();
        vo.setRowNo(check.row.getRowNo());
        vo.setStudentNo(check.row.getStudentNo());
        vo.setName(check.row.getName());
        vo.setValid(check.errors.isEmpty());
        vo.setErrors(List.copyOf(check.errors));
        return vo;
    }

    private ImportTaskVO toVO(SysImportTask task) {
        ImportTaskVO vo = new ImportTaskVO();
        vo.setId(task.getId());
        vo.setFileName(task.getFileName());
        vo.setClassCodes(task.getClassCodes());
        vo.setTotalRows(task.getTotalRows() == null ? 0 : task.getTotalRows());
        vo.setSuccessRows(task.getSuccessRows() == null ? 0 : task.getSuccessRows());
        vo.setFailedRows(task.getFailedRows() == null ? 0 : task.getFailedRows());
        vo.setStatus(task.getStatus());
        vo.setOperatorId(task.getOperatorId());
        vo.setCreatedAt(task.getCreatedAt());
        return vo;
    }

    /** 身份证重复的提示：能看学号的人给学号，辅导员只给「去核对」的动作指引。 */
    private String describeIdCardConflict(StuStudent student, CurrentUser user) {
        if (user != null && user.canManageSystem()) {
            return "身份证号已存在（学号 " + nullSafe(student.getStudentNo()) + "）";
        }
        return "身份证号已存在学生档案，请核对学生是否已在校或已在其他班级建档";
    }

    /** 从 DuplicateKeyException 里识别撞了哪个唯一索引；结果只用于选文案，不进回执。 */
    private String duplicateKeyName(DuplicateKeyException ex) {
        Throwable specific = ex.getMostSpecificCause();
        String message = specific == null ? null : specific.getMessage();
        if (message == null) {
            message = rootMessage(ex);
        }
        String lower = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (lower.contains("uk_stu_id_card_hash")) {
            return "ID_CARD";
        }
        if (lower.contains("uk_stu_student_no")) {
            return "STUDENT_NO";
        }
        if (lower.contains("uk_sys_user_username")) {
            return "USERNAME";
        }
        return "OTHER";
    }

    private String duplicateKeyMessage(String key) {
        return switch (key) {
            case "ID_CARD" -> "身份证号已存在学生档案（可能被并发导入占用），请核对学生是否已在校";
            case "STUDENT_NO", "USERNAME" -> "学号已存在，不能重复导入";
            default -> "与已有学生数据冲突，请核对学号和身份证号";
        };
    }

    /**
     * 回执里能出现的异常文案。
     *
     * <p>数据库异常一律折叠成一句可操作的话：SQL 原文会泄露表名/索引名，且对学生、
     * 辅导员没有任何指导意义。非数据库异常保留根因（截断 120 字），便于现场排查。</p>
     */
    private String safeFailureMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        if (ex instanceof DataAccessException || root instanceof DataAccessException
                || root instanceof SQLException) {
            return "数据写入失败，请稍后重试或联系管理员";
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return message.length() > 120 ? message.substring(0, 120) + "…" : message;
    }

    private String rootMessage(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    /**
     * 物化失败标记。
     *
     * <p>只有它会被原样拼进回执：message 里已带「基础字段物化失败：」前缀，
     * 若继续走 {@link #rootMessage} 拆到最底层，前缀和语义都会丢失。</p>
     */
    private static class MaterializeFailure extends RuntimeException {

        MaterializeFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 行 + 错误。 */
    private static class RowCheck {

        private final StudentRow row;

        private final List<String> errors = new ArrayList<>();

        RowCheck(StudentRow row) {
            this.row = row;
        }
    }
}
