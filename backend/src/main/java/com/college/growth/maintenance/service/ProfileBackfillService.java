package com.college.growth.maintenance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.ProfileStatusEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.mapper.ArcProfileMapper;
import com.college.growth.common.profile.service.ProfileMaterializeService;
import com.college.growth.common.result.ResultCode;
import com.college.growth.common.util.TextUtils;
import com.college.growth.maintenance.vo.ProfileBackfillResultVO;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 存量档案回填：把「建了壳、却没写字段值」的历史档案按学籍主数据补齐。
 *
 * <p>物化只在导入/建档「新建档案」时执行，上线前已经存在的空档案不会自愈：
 * 学生首次打开仍是空白、完成度仍是 0，直到他保存或提交一次。本服务是一次性补偿入口，
 * 由系统管理员显式触发，幂等（只补空缺、不覆盖已有值），可重复执行。</p>
 *
 * <p><b>为什么按主键 keyset 分页、每条档案独立事务</b>：全量档案可能上万条，
 * 一次性大事务会长时间持锁；单条失败也不应该让整轮回填回滚。分页不用 OFFSET，
 * 避免翻到后面时全表扫描。</p>
 *
 * <p><b>为什么跳过 LOCKED</b>：毕业归档是终态，字段值不允许再被任何同步改写；
 * 回填属于运维补救，没有绕过归档锁的正当理由。</p>
 */
@Service
public class ProfileBackfillService {

    private static final Logger log = LoggerFactory.getLogger(ProfileBackfillService.class);

    /** 默认每页档案数。 */
    private static final int DEFAULT_PAGE_SIZE = 200;

    /** 单页上限：再大就会让事务变长，失去「逐条提交」的意义。 */
    private static final int MAX_PAGE_SIZE = 1000;

    /** 最多回传的失败样本数，避免一次回填把响应撑爆。 */
    private static final int MAX_FAILURE_SAMPLES = 20;

    /** 单条失败原因的最大长度。 */
    private static final int MAX_REASON_LENGTH = 200;

    private final ArcProfileMapper profileMapper;

    private final ProfileMaterializeService materializeService;

    private final FieldDefService fieldDefService;

    private final AuditLogService auditLogService;

    private final TransactionTemplate transactionTemplate;

    public ProfileBackfillService(ArcProfileMapper profileMapper,
                                  ProfileMaterializeService materializeService,
                                  FieldDefService fieldDefService,
                                  AuditLogService auditLogService,
                                  PlatformTransactionManager transactionManager) {
        this.profileMapper = profileMapper;
        this.materializeService = materializeService;
        this.fieldDefService = fieldDefService;
        this.auditLogService = auditLogService;
        // 每条档案一个事务：单条失败只回滚这一条，其余档案继续回填。
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 执行回填。
     *
     * @param sectionCode 只回填指定板块（如 BASIC）；为空表示全部板块，无 SIS 字段的板块会被物化逻辑直接跳过
     * @param pageSize    每页档案数，为空取默认值，超过上限按上限截断
     * @return 扫描/补齐/失败统计
     */
    public ProfileBackfillResultVO backfill(String sectionCode, Integer pageSize) {
        CurrentUser user = UserContext.get();
        if (user == null || !user.canManageSystem()) {
            throw new BusinessException(ResultCode.DATA_SCOPE_DENIED, "仅系统管理员可执行存量档案回填");
        }
        int size = normalizePageSize(pageSize);
        String section = TextUtils.isBlank(sectionCode) ? null : sectionCode.trim().toUpperCase(Locale.ROOT);
        long startedAt = System.currentTimeMillis();

        int scanned = 0;
        int updated = 0;
        int unchanged = 0;
        int failed = 0;
        int writtenFields = 0;
        List<String> failures = new ArrayList<>();
        // 字段定义是静态配置：整轮回填按板块缓存，避免每条档案都查一次。
        Map<String, List<ArcFieldDef>> defsBySection = new HashMap<>();
        long cursor = 0L;

        while (true) {
            List<ArcProfile> page = profileMapper.selectList(Wrappers.<ArcProfile>lambdaQuery()
                    .gt(ArcProfile::getId, cursor)
                    .ne(ArcProfile::getStatus, ProfileStatusEnum.LOCKED.name())
                    .eq(section != null, ArcProfile::getSectionCode, section)
                    .orderByAsc(ArcProfile::getId)
                    .last("limit " + size));
            if (page.isEmpty()) {
                break;
            }
            for (ArcProfile profile : page) {
                scanned++;
                cursor = profile.getId();
                List<ArcFieldDef> defs = defsBySection.computeIfAbsent(
                        profile.getSectionCode(), fieldDefService::listActive);
                try {
                    int[] written = {0};
                    // 单条档案一个事务：字段值、变更日志、完成度要么全成功、要么全回滚。
                    transactionTemplate.executeWithoutResult(status ->
                            written[0] = materializeService.materialize(profile, defs));
                    if (written[0] > 0) {
                        updated++;
                        writtenFields += written[0];
                    } else {
                        unchanged++;
                    }
                } catch (RuntimeException ex) {
                    failed++;
                    if (failures.size() < MAX_FAILURE_SAMPLES) {
                        failures.add(profile.getId() + "：" + reasonOf(ex));
                    }
                    log.warn("存量档案回填失败 profileId={} studentId={} section={}",
                            profile.getId(), profile.getStudentId(), profile.getSectionCode(), ex);
                }
            }
            if (page.size() < size) {
                break;
            }
        }

        ProfileBackfillResultVO result = new ProfileBackfillResultVO();
        result.setSectionCode(section);
        result.setScannedProfiles(scanned);
        result.setUpdatedProfiles(updated);
        result.setUnchangedProfiles(unchanged);
        result.setWrittenFields(writtenFields);
        result.setFailedProfiles(failed);
        result.setFailures(failures);
        result.setElapsedMs(System.currentTimeMillis() - startedAt);
        auditLogService.record(AuditLogService.BIZ_COMPLETION, AuditLogService.TARGET_PROFILE,
                null, null, section, null, AuditLogService.ACTION_SYNC,
                "存量档案回填：扫描 " + scanned + "，补齐 " + updated + " 份档案/" + writtenFields
                        + " 个字段，失败 " + failed + " 份");
        log.info("存量档案回填完成 section={} scanned={} updated={} unchanged={} failed={} writtenFields={} elapsedMs={}",
                section, scanned, updated, unchanged, failed, writtenFields, result.getElapsedMs());
        return result;
    }

    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    private String reasonOf(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage() == null
                ? current.getClass().getSimpleName() : current.getMessage();
        return message.length() > MAX_REASON_LENGTH
                ? message.substring(0, MAX_REASON_LENGTH) : message;
    }
}
