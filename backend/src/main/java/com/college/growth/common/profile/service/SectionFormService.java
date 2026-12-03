package com.college.growth.common.profile.service;

import com.college.growth.academic.util.AcademicSectionUtils;
import com.college.growth.career.util.CareerSectionUtils;
import com.college.growth.interest.util.InterestSectionUtils;
import com.college.growth.life.util.LifeSectionUtils;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.enums.SectionCodeEnum;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.FieldOption;
import com.college.growth.common.field.FieldSourceEnum;
import com.college.growth.common.field.FieldValues;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.field.validation.FieldValidatorRegistry;
import com.college.growth.common.log.service.ChangeLogService;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.FieldValueCodec;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.result.FieldErrorDetail;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.review.service.ProfileWorkflowService;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.ArrayList;
import com.college.growth.basic.vo.FieldMetaVO;
import com.college.growth.common.field.SensitiveMasker;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 学业发展与兴趣特长的字段表单，共用档案、字段定义和审核状态机。 */
@Service
@RequiredArgsConstructor
public class SectionFormService {
    private final ProfileLocator locator;
    private final ArcProfileMapper profiles;
    private final ProfileItemService itemService;
    private final FieldDefService definitions;
    private final FieldValidatorRegistry validators;
    private final ProfileWorkflowService workflow;
    private final StudentClassService classes;
    private final ChangeLogService history;
    private final ProfileCompletenessService completeness;

    @Transactional(readOnly = true)
    public SectionFormView detail(Long studentId, String academicYear, SectionCodeEnum section) {
        String year = AcademicYearUtils.resolve(academicYear);
        CurrentUser user = UserContext.get();
        if (!user.canReadBusinessData()) {
            return new SectionFormView("DRAFT", Map.of(), false, List.of());
        }
        classes.requireStudentScope(studentId, year, user);
        ArcProfile profile = locator.find(studentId, section.name(), year);
        var items = itemService.loadByProfile(profile == null ? null : profile.getId());
        String status = profile == null ? "DRAFT" : profile.getStatus();
        Map<String, Object> fields = new LinkedHashMap<>();
        var metadata = new ArrayList<FieldMetaVO>();
        boolean writable = ProfileStatusEnum.valueOf(status).isWritable();
        for (var def : definitions.listActive(section.name())) {
            if (user.isAdminWithGrant() || user.isViewer() || hasRole(def.getVisibleRoles(), user)) {
                int level = def.getSensitiveLevel() == null ? 0 : def.getSensitiveLevel();
                boolean masked = level >= 2 || level == 1 && user.isStudent();
                ArcProfileItem item = items.get(def.getFieldCode());
                Object value = displayValue(def, FieldValueCodec.read(def, item));
                fields.put(shortName(def), masked ? SensitiveMasker.maskValue(def.getFieldCode(), value) : value);
                FieldMetaVO meta = FieldMetaVO.from(def, writable && !user.isAdminWithGrant()
                        && !user.isViewer()
                        && hasRole(def.getEditableRoles(), user), masked);
                // 学生提交的 STU_CFM 修改申请对外仍显示正式值，候选值单独下发，
                // 由前端「待确认」区展示并交给辅导员确认/驳回。
                boolean pending = item != null && item.hasPending();
                meta.setPendingConfirm(pending);
                if (pending) {
                    Object pendingValue = displayValue(def, FieldValueCodec.readPending(def, item));
                    meta.setPendingValue(masked
                            ? SensitiveMasker.maskValue(def.getFieldCode(), pendingValue) : pendingValue);
                }
                metadata.add(meta);
            }
        }
        return new SectionFormView(status, fields, metadata.stream().anyMatch(FieldMetaVO::getEditable), metadata);
    }

    /**
     * 历史值命中停用字典项时显示「label（已停用）」，不把原始 value 直接丢给用户。
     * 只影响展示；保存时仍会按当前启用选项校验，要求用户主动移除停用项。
     */
    private Object displayValue(ArcFieldDef def, Object value) {
        if (value == null || def.getOptionsJson() == null || def.getOptionsJson().isBlank()) {
            return value;
        }
        List<FieldOption> options = FieldOption.parse(def.getOptionsJson());
        if (options.isEmpty()) {
            return value;
        }
        // 单选控件按 value 绑定 option：保留原始码，停用项由 option.disabled 标识，
        // 标签里的「（历史）」由字段配置提供。若在这里改成「标签（已停用）」，
        // select 的 v-model 就对不上任何 option，历史值会显示成空白。
        if ("SELECT".equals(def.getFieldType()) || "RADIO".equals(def.getFieldType())) {
            return value;
        }
        Map<String, FieldOption> byValue = options.stream()
                .collect(Collectors.toMap(FieldOption::value, option -> option, (a, b) -> a));
        if (value instanceof String text) {
            return displayOne(text, byValue);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(item -> item instanceof String text
                    ? displayOne(text, byValue) : item).toList();
        }
        return value;
    }

    private Object displayOne(String value, Map<String, FieldOption> byValue) {
        FieldOption option = byValue.get(value);
        return option != null && option.disabled() ? option.label() + "（已停用）" : value;
    }

    @Transactional
    public void save(Long studentId, String academicYear, SectionCodeEnum section, Map<String, Object> fields) {
        String year = AcademicYearUtils.resolve(academicYear);
        CurrentUser user = UserContext.get();
        denyAdminContentEdit(user);
        denyViewerContentEdit(user);
        classes.requireStudentScope(studentId, year, user);
        if (fields.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "没有需要保存的字段");
        }
        ArcProfile profile = locator.find(studentId, section.name(), year);
        var items = itemService.loadByProfile(profile == null ? null : profile.getId());
        if (profile != null && !ProfileStatusEnum.valueOf(profile.getStatus()).isWritable()) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "当前状态不能修改内容");
        }
        Map<String, ArcFieldDef> defs = new LinkedHashMap<>();
        Map<String, Object> values = new LinkedHashMap<>();
        for (var def : definitions.listActive(section.name())) {
            defs.put(shortName(def), def);
            values.put(shortName(def), FieldValueCodec.read(def, items.get(def.getFieldCode())));
        }
        for (var entry : fields.entrySet()) {
            var def = defs.get(entry.getKey());
            if (def == null) {
                throw new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, "字段不存在或已停用：" + entry.getKey());
            }
            if (user.isAdminWithGrant() || !hasRole(def.getEditableRoles(), user)) {
                throw new BusinessException(ResultCode.FIELD_NOT_EDITABLE, "无权修改：" + def.getFieldName());
            }
            Object value = entry.getValue();
            // NUMBER 字段允许直接传 JSON 数字：契约上它就是整数/小数（openapi 里 stressScore 为 integer），
            // 前端按控件类型发 Number 是最自然的写法；强制字符串会让「填 3 报类型错误」变成必然。
            // 其余非文本类型仍然只收字符串或数组，避免对象/布尔混进 value_text。
            boolean numericField = "NUMBER".equals(def.getFieldType());
            if (value != null && !(value instanceof String) && !(value instanceof List<?>)
                    && !(numericField && value instanceof Number)) {
                throw new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, "字段值类型错误：" + def.getFieldName());
            }
            boolean listField = "STRING_LIST".equals(def.getValidator());
            // 附件字段既接受单个文件 ID（字符串），也接受多个 ID（数组）；其余字段仍按
            // 「STRING_LIST 必须是数组、非列表字段不能传数组」收口。
            boolean fileField = "FILE_ID".equals(def.getValidator());
            if (value != null && !fileField && listField != (value instanceof List<?>)) {
                throw new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, "字段值类型错误：" + def.getFieldName());
            }
            validate(def, value instanceof String ? FieldValueCodec.toText(value) : value);
        }
        values.putAll(fields);
        validateForm(section, values);
        if (profile == null) {
            profile = new ArcProfile();
            profile.setStudentId(studentId);
            profile.setSectionCode(section.name());
            profile.setAcademicYear(year);
            profile.setStatus("DRAFT");
            profile.setVersion(0);
            try {
                profiles.insert(profile);
            } catch (DuplicateKeyException ex) {
                throw new BusinessException(ResultCode.VERSION_CONFLICT);
            }
        }
        for (var entry : fields.entrySet()) {
            var def = defs.get(entry.getKey());
            var item = items.computeIfAbsent(def.getFieldCode(), key -> new ArcProfileItem());
            var before = FieldValueCodec.read(def, item);
            if (item.getId() == null) {
                item.setConfirmStatus("NONE");
            }
            item.setProfileId(profile.getId());
            item.setFieldCode(def.getFieldCode());
            item.setUpdatedBy(user.userId());

            // STU_CFM：学生修改不直接生效，先写 pending_*，由本班辅导员确认/驳回；
            // 辅导员本人修改则直接写正式值并标记已确认（与基本信息板块同一口径）。
            FieldSourceEnum source = FieldSourceEnum.fromCode(def.getSource());
            boolean studentRequest = source.requiresConfirmation() && user.isStudent();
            if (studentRequest) {
                Object incoming = entry.getValue();
                if (!item.hasPending() && FieldValueCodec.same(def, before, incoming)) {
                    continue;
                }
                FieldValueCodec.writePending(item, def, incoming);
                item.setConfirmStatus("PENDING");
                item.setConfirmedBy(null);
                item.setConfirmedAt(null);
                itemService.save(item);
                history.record(profile, ChangeLogService.BIZ_FIELD_EDIT, def.getFieldCode(),
                        logValue(def, before), logValue(def, incoming), null, null, "学生提交修改申请");
                continue;
            }

            FieldValueCodec.write(item, def, entry.getValue());
            FieldValueCodec.clearPending(item);
            boolean confirmed = source.requiresConfirmation();
            item.setConfirmStatus(confirmed ? "APPROVED" : "NONE");
            if (confirmed) {
                item.setConfirmedBy(user.userId());
                item.setConfirmedAt(LocalDateTime.now());
            }
            itemService.save(item);
            history.record(profile, ChangeLogService.BIZ_FIELD_EDIT, def.getFieldCode(),
                    logValue(def, before), logValue(def, FieldValueCodec.read(def, item)), null, null, null);
        }
        completeness.refresh(profile, items);
    }

    @Transactional
    public void submit(Long studentId, String academicYear, SectionCodeEnum section) {
        String year = AcademicYearUtils.resolve(academicYear);
        requireOwner(studentId);
        ArcProfile profile = locator.find(studentId, section.name(), year);
        if (profile == null) {
            throw new BusinessException(ResultCode.REQUIRED_FIELD_MISSING, "档案尚未填写");
        }
        var items = itemService.loadByProfile(profile.getId());
        Map<String, Object> values = new LinkedHashMap<>();
        var defs = definitions.listActive(section.name());
        if (defs.isEmpty()) {
            throw new BusinessException(ResultCode.STATE_CONFLICT, "板块尚未配置字段");
        }
        for (var def : defs) {
            // 正式值为空时取待确认值：学生刚提交、辅导员尚未确认的修改申请，
            // 也应参与提交校验，否则会被误判成「什么都没填」。
            var value = effectiveValue(def, items.get(def.getFieldCode()));
            if (def.isRequiredFlag() && FieldValues.isEmpty(value)) {
                throw new BusinessException(ResultCode.REQUIRED_FIELD_MISSING, "必填内容未填写",
                        List.of(new FieldErrorDetail(def.getFieldCode(), "REQUIRED", "必填内容未填写")));
            }
            validate(def, value);
            values.put(shortName(def), value);
        }
        validateForm(section, values);
        workflow.submit(profile, "学生提交");
    }

    @Transactional
    public void withdraw(Long studentId, String year, SectionCodeEnum section) {
        requireOwner(studentId);
        workflow.withdraw(locator.require(studentId, section.name(), AcademicYearUtils.resolve(year), section.getLabel()));
    }

    private void requireOwner(Long studentId) {
        var user = UserContext.get();
        denyAdminContentEdit(user);
        if (!user.isStudent() || !studentId.equals(user.userId())) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "仅学生本人可操作");
        }
    }

    /**
     * 管理员只配置权限，不写内容。板块一与学业/兴趣共用同一口径，
     * 避免同是管理员在不同板块拿到不同错误码（这里与 BasicSectionServiceImpl 对齐）。
     */
    private void denyAdminContentEdit(CurrentUser user) {
        if (user.role() == UserRoleEnum.ADMIN) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED,
                    "管理员只负责配置字段权限，不能修改档案内容");
        }
    }

    /** 查阅员是全院只读角色：任何写操作都必须拒绝，即使绕过了路由入口。 */
    private void denyViewerContentEdit(CurrentUser user) {
        if (user.isViewer()) {
            throw new BusinessException(ResultCode.PERMISSION_DENIED,
                    "查阅员为只读角色，不能修改档案内容");
        }
    }

    private String shortName(ArcFieldDef def) {
        return def.getFieldCode().substring(def.getFieldCode().indexOf('.') + 1);
    }

    private String logValue(ArcFieldDef def, Object value) {
        if (value != null && def.getSensitiveLevel() != null && def.getSensitiveLevel() > 0) {
            return "***";
        }
        return value == null ? null : FieldValues.truncate(value instanceof String s ? s : FieldValueCodec.toJson(value), 500);
    }

    private boolean hasRole(String roles, CurrentUser user) {
        return roles != null && Arrays.stream(roles.split(",")).anyMatch(s -> s.trim().equals(user.role().name()));
    }

    /** 有效值：正式值为空时取待确认值，供提交校验与跨字段规则使用。 */
    private Object effectiveValue(ArcFieldDef def, ArcProfileItem item) {
        Object value = FieldValueCodec.read(def, item);
        if (!FieldValues.isEmpty(value)) {
            return value;
        }
        return FieldValueCodec.readPending(def, item);
    }

    private void validate(ArcFieldDef def, Object value) {
        validators.validate(def, value).ifPresent(message -> {
            throw new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, message,
                    List.of(new FieldErrorDetail(def.getFieldCode(), def.getValidator(), message)));
        });
    }

    private void validateForm(SectionCodeEnum section, Map<String, Object> values) {
        switch (section) {
            case ACADEMIC -> AcademicSectionUtils.validateFields(values);
            case INTEREST -> InterestSectionUtils.validateFields(values);
            case LIFE -> LifeSectionUtils.validateFields(values);
            case CAREER -> CareerSectionUtils.validateFields(values);
            default -> throw new IllegalArgumentException("不支持的表单：" + section);
        }
    }
}
