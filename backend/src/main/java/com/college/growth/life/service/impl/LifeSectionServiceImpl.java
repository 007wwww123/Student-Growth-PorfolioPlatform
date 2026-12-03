package com.college.growth.life.service.impl;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.FieldValues;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.field.validation.FieldValidatorRegistry;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.log.service.ChangeLogService;
import com.college.growth.basic.vo.FieldMetaVO;
import com.college.growth.common.org.service.StudentClassService;
import com.college.growth.common.profile.FieldValueCodec;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.profile.service.PendingFieldService;
import com.college.growth.common.profile.service.ProfileCompletenessService;
import com.college.growth.common.profile.service.ProfileItemService;
import com.college.growth.common.profile.service.ProfileLocator;
import com.college.growth.common.profile.service.SectionFormService;
import com.college.growth.common.profile.vo.PendingFieldVO;
import com.college.growth.common.result.FieldErrorDetail;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.util.AcademicYearUtils;
import com.college.growth.common.util.TextUtils;
import com.college.growth.life.dto.LifeReviewCorrectionDTO;
import com.college.growth.life.dto.LifeSectionSaveDTO;
import com.college.growth.life.service.LifeSectionService;
import com.college.growth.life.util.LifeSectionUtils;
import com.college.growth.life.vo.LifeSectionVO;
import com.college.growth.review.service.ProfileWorkflowService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.college.growth.common.enums.SectionCodeEnum.LIFE;

/**
 * 板块四 生活心理（LIFE）业务实现。
 *
 * <p>查询 / 保存 / 提交 / 撤回全部委托 {@link SectionFormService}：
 * 字段渲染、可见与可编辑判定、逐字段校验、状态机与双日志都在那里，
 * 本板块只负责「板块级」的差异——关注标记的派生与板块自有规则。</p>
 *
 * <p>为什么不再各板块写一份：字段定义是唯一来源（{@code arc_field_def}），
 * 若每个板块自己拼字段、自己改状态，六份实现迟早出现「同一个状态在不同板块能改」这类偏差。</p>
 */
@Service
@RequiredArgsConstructor
public class LifeSectionServiceImpl implements LifeSectionService {

    /** 关注标记字段短名：由压力自评与情绪派生，固定不可编辑。 */
    private static final String CARE_FLAG_KEY = "careFlag";

    /** 派生关注标记要读的两个字段编码。 */
    private static final String STRESS_SCORE_CODE = "life.stressScore";

    private static final String MOOD_CODE = "life.mood";

    /** 审核期允许辅导员修正的字段短名。 */
    private static final Set<String> REVIEW_CORRECTABLE_KEYS = Set.of("aidSource", "aidNeed");

    private final SectionFormService forms;

    private final ProfileLocator locator;

    private final ProfileItemService itemService;

    private final ProfileCompletenessService completeness;

    private final ChangeLogService history;

    private final FieldDefService definitions;

    private final FieldValidatorRegistry validators;

    private final StudentClassService classes;

    private final ProfileWorkflowService workflow;

    private final AuditLogService audit;

    private final PendingFieldService pendingFieldService;

    @Override
    public LifeSectionVO detail(Long studentId, String academicYear) {
        String year = AcademicYearUtils.resolve(academicYear);
        CurrentUser user = UserContext.get();
        // 未持临时授权的管理员没有业务数据权限：返回空视图，与板块一口径一致。
        if (!user.canReadBusinessData()) {
            return emptyView(studentId, year);
        }
        var form = forms.detail(studentId, year, LIFE);
        ArcProfile profile = locator.find(studentId, LIFE.name(), year);

        LifeSectionVO vo = new LifeSectionVO();
        vo.setStudentId(studentId);
        vo.setAcademicYear(year);
        vo.setSectionCode(LIFE.name());
        vo.setSectionName(LIFE.getLabel());
        vo.setStatus(form.status());
        Map<String, Object> fields = withCareFlag(form.fields(), form.fieldMeta(), profile);
        List<FieldMetaVO> metas = new ArrayList<>(form.fieldMeta());
        // 旧个性描述只读保留：有历史值才展示，新档案不必看到一个空的「（历史）」输入框。
        if (FieldValues.isEmpty(fields.get("personality"))) {
            fields.remove("personality");
            metas.removeIf(meta -> "personality".equals(meta.getKey()));
        }
        vo.setFields(withDerivedValues(fields));
        vo.setFieldMeta(metas);
        vo.setEditable(form.editable());
        // 完成度按当前库里的值现算：学工导入与辅导员代填都不经过保存接口，
        // 只读 arc_profile.completeness 会拿到过期百分比。
        vo.setCompleteness(profile == null ? BigDecimal.ZERO : completeness.compute(profile));
        vo.setSubmitCount(countOf(profile, true));
        vo.setWithdrawCount(countOf(profile, false));
        vo.setSubmittedAt(profile == null ? null : profile.getSubmittedAt());
        attachReviewTrace(vo, profile);
        return vo;
    }

    @Override
    public void save(Long studentId, LifeSectionSaveDTO dto) {
        forms.save(studentId, dto.getAcademicYear(), LIFE, dto.getFields());
    }

    @Override
    public void submit(Long studentId, String academicYear) {
        forms.submit(studentId, academicYear, LIFE);
    }

    @Override
    public void withdraw(Long studentId, String academicYear) {
        forms.withdraw(studentId, academicYear, LIFE);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LifeSectionVO reviewCorrect(Long studentId, LifeReviewCorrectionDTO dto) {
        if (dto == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "缺少审核修正内容");
        }
        String year = AcademicYearUtils.resolve(dto.getAcademicYear());
        CurrentUser user = UserContext.get();
        // 数据范围与审核一致：必须是该班现任辅导员；学生、其他班辅导员、管理员都不能走这条通道。
        if (!user.isCounselor() || user.userId() == null
                || !classes.isCounselorOf(studentId, year, user.userId())) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "仅该班现任辅导员可以修正与认定");
        }
        ArcProfile profile = locator.find(studentId, LIFE.name(), year);
        if (profile == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING,
                    "该学生本学年「生活心理」板块尚未建档");
        }
        ProfileStatusEnum current = ProfileStatusEnum.valueOf(profile.getStatus());
        if (current != ProfileStatusEnum.SUBMITTED) {
            throw new BusinessException(ResultCode.STATE_CONFLICT,
                    "当前状态为「" + current.getLabel() + "」，只有已提交待审的板块可以修正与认定");
        }

        String decision = TextUtils.isBlank(dto.getDecision())
                ? null : dto.getDecision().trim().toUpperCase();
        if (decision != null && !"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw new BusinessException(ResultCode.PARAM_INVALID, "审核结论只能是 APPROVE 或 REJECT");
        }
        Map<String, Object> corrections = dto.getFields() == null ? Map.of() : dto.getFields();
        if (corrections.isEmpty() && decision == null) {
            throw new BusinessException(ResultCode.PARAM_MISSING, "没有需要保存的修正内容");
        }

        if (!corrections.isEmpty()) {
            applyCorrections(profile, corrections, user);
        }
        // 修正与结论在同一事务：任一步失败，字段值、审核状态与认定结果一起回滚。
        if ("APPROVE".equals(decision)) {
            workflow.approve(profile, dto.getComment());
        } else if ("REJECT".equals(decision)) {
            workflow.reject(profile, dto.getReason());
        }
        return detail(studentId, year);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PendingFieldVO confirmField(Long studentId, String fieldCode, String academicYear) {
        return pendingFieldService.confirm(studentId, LIFE.name(), fieldCode, academicYear);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rejectField(Long studentId, String fieldCode, String academicYear) {
        pendingFieldService.reject(studentId, LIFE.name(), fieldCode, academicYear);
    }

    /**
     * 写入审核期修正值。
     *
     * <p>只接受字段白名单内的两个字段；每个字段都走「字段定义 + 校验器」的同一套校验，
     * 避免出现「页面能改、后端按另一套规格存」的第二份规则。</p>
     */
    private void applyCorrections(ArcProfile profile, Map<String, Object> corrections, CurrentUser user) {
        Map<String, ArcFieldDef> defs = definitions.listActive(LIFE.name()).stream()
                .collect(Collectors.toMap(this::shortName, def -> def, (left, right) -> left,
                        LinkedHashMap::new));
        Map<String, ArcProfileItem> items = itemService.loadByProfile(profile.getId());
        for (Map.Entry<String, Object> entry : corrections.entrySet()) {
            String key = entry.getKey();
            if (!REVIEW_CORRECTABLE_KEYS.contains(key)) {
                throw new BusinessException(ResultCode.FIELD_NOT_EDITABLE,
                        "审核期只允许修正资助来源与资助认定结论：" + key);
            }
            ArcFieldDef def = defs.get(key);
            if (def == null) {
                throw new BusinessException(ResultCode.FIELD_VALIDATION_FAILED,
                        "字段不存在或已停用：" + key);
            }
            Object value = entry.getValue();
            if ("aidSource".equals(key)) {
                LifeSectionUtils.validateAidSource(value);
            } else {
                LifeSectionUtils.validateAidNeed(value);
            }
            if (value != null) {
                Optional<String> message = validators.validate(def, value);
                if (message.isPresent()) {
                    throw fieldError(def, message.get());
                }
            }
            ArcProfileItem item = items.computeIfAbsent(def.getFieldCode(),
                    code -> newItem(profile, def));
            Object before = FieldValueCodec.read(def, item);
            if (FieldValueCodec.same(def, before, value)) {
                continue;
            }
            FieldValueCodec.write(item, def, value);
            FieldValueCodec.clearPending(item);
            item.setConfirmStatus("NONE");
            item.setConfirmedBy(null);
            item.setConfirmedAt(null);
            item.setUpdatedBy(user.userId());
            itemService.save(item);
            history.record(profile, ChangeLogService.BIZ_REVIEW, def.getFieldCode(),
                    logValue(before), logValue(value), null, null, "辅导员审核修正");
            audit.record(AuditLogService.BIZ_REVIEW, AuditLogService.TARGET_PROFILE,
                    profile.getId(), profile.getStudentId(), LIFE.name(), def.getFieldCode(),
                    AuditLogService.ACTION_CORRECT, "审核期修正：" + def.getFieldName());
        }
    }

    private ArcProfileItem newItem(ArcProfile profile, ArcFieldDef def) {
        ArcProfileItem item = new ArcProfileItem();
        item.setProfileId(profile.getId());
        item.setFieldCode(def.getFieldCode());
        item.setConfirmStatus("NONE");
        return item;
    }

    private String shortName(ArcFieldDef def) {
        return def.getFieldCode().substring(def.getFieldCode().indexOf('.') + 1);
    }

    private BusinessException fieldError(ArcFieldDef def, String message) {
        return new BusinessException(ResultCode.FIELD_VALIDATION_FAILED, message,
                List.of(new FieldErrorDetail(def.getFieldCode(), def.getValidator(), message)));
    }

    /** 变更日志值：多选用顿号连接，超长截断；本板块两个可修正字段都不是敏感字段。 */
    private String logValue(Object value) {
        if (FieldValues.isEmpty(value)) {
            return null;
        }
        if (value instanceof List<?> list) {
            return FieldValues.truncate(
                    list.stream().map(String::valueOf).collect(Collectors.joining("、")), 500);
        }
        return FieldValues.truncate(String.valueOf(value), 500);
    }

    /**
     * 回填派生/默认展示值。
     *
     * <p>认定结论为空时显示「待判断」，而不是让前端把空白当成「无需资助」。
     * 只有字段定义确实下发了该字段时才补，避免对不可见角色凭空多出一个值。</p>
     */
    private Map<String, Object> withDerivedValues(Map<String, Object> values) {
        Map<String, Object> merged = new LinkedHashMap<>(values);
        if (merged.containsKey("aidNeed")) {
            merged.put("aidNeed", LifeSectionUtils.aidNeedOrDefault(merged.get("aidNeed")));
        }
        return merged;
    }

    /**
     * 回填关注标记。
     *
     * <p>careFlag 是派生字段（source=SYS、editable_roles 为空），不落 {@code arc_profile_item}：
     * 一旦落库就会有人去「手工修正」，把派生值变成第二份事实。这里在读取时按
     * 压力自评与情绪现算，与 {@link LifeSectionUtils#deriveCareFlag} 同一口径。</p>
     *
     * <p>只在字段定义下发了该字段时才回填：当前角色看不到该字段（如被配置为对老师不可见）时，
     * 不应凭空多出一个没有 fieldMeta 的值。</p>
     *
     * <p>取值来源有一个坑：压力自评对辅导员不可见（visible_roles=STU），所以辅导员的
     * {@code fields} 里没有 stressScore，不能从「当前视图」推导——否则辅导员看到的关注标记
     * 永远是 0，恰好把唯一能看的结论弄错。视图里缺值时回落到库内原值。</p>
     */
    private Map<String, Object> withCareFlag(Map<String, Object> values,
                                             List<FieldMetaVO> metas,
                                             ArcProfile profile) {
        Map<String, Object> merged = new LinkedHashMap<>(values);
        boolean exposed = metas.stream().anyMatch(meta -> CARE_FLAG_KEY.equals(meta.getKey()));
        if (!exposed) {
            return merged;
        }
        Integer score = LifeSectionUtils.parseStressScore(merged.get("stressScore"));
        Object mood = merged.get("mood");
        if ((score == null || mood == null) && profile != null) {
            Map<String, ArcProfileItem> items = itemService.loadByProfile(profile.getId());
            if (score == null) {
                score = LifeSectionUtils.parseStressScore(storedText(items, STRESS_SCORE_CODE));
            }
            if (mood == null) {
                mood = storedText(items, MOOD_CODE);
            }
        }
        merged.put(CARE_FLAG_KEY, LifeSectionUtils.deriveCareFlag(
                score, mood == null ? null : String.valueOf(mood)));
        return merged;
    }

    /** 读库内文本值；字段使用 JSON 列存储时返回 null（本板块这两项都是文本列）。 */
    private String storedText(Map<String, ArcProfileItem> items, String fieldCode) {
        ArcProfileItem item = items.get(fieldCode);
        return item == null ? null : item.getValueText();
    }

    /** 无业务数据权限时的空视图：只有信封，没有字段与权限位。 */
    private LifeSectionVO emptyView(Long studentId, String year) {
        LifeSectionVO vo = new LifeSectionVO();
        vo.setStudentId(studentId);
        vo.setAcademicYear(year);
        vo.setSectionCode(LIFE.name());
        vo.setSectionName(LIFE.getLabel());
        vo.setStatus(ProfileStatusEnum.DRAFT.name());
        vo.setFields(Map.of());
        vo.setFieldMeta(List.of());
        vo.setEditable(false);
        vo.setCompleteness(BigDecimal.ZERO);
        vo.setSubmitCount(0);
        vo.setWithdrawCount(0);
        return vo;
    }

    /**
     * 回填最近一次退回理由。
     *
     * <p>只在「已退回」状态返回：退回后学生保存草稿不改状态，理由照常可见；
     * 重新提交后不再返回，避免上一次的审核结论被当成当前结论。</p>
     */
    private void attachReviewTrace(LifeSectionVO vo, ArcProfile profile) {
        if (profile == null || !ProfileStatusEnum.RETURNED.name().equals(vo.getStatus())) {
            return;
        }
        history.findLatestReturnNote(profile.getId()).ifPresent(note -> {
            vo.setReviewReason(note.getReason());
            vo.setReviewedAt(note.getCreatedAt());
        });
    }

    private int countOf(ArcProfile profile, boolean submit) {
        if (profile == null) {
            return 0;
        }
        Integer value = submit ? profile.getSubmitCount() : profile.getWithdrawCount();
        return value == null ? 0 : value;
    }
}
