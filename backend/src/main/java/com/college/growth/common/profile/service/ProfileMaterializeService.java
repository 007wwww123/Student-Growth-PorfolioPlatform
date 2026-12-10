package com.college.growth.common.profile.service;

import com.college.growth.common.field.entity.ArcFieldDef;
import com.college.growth.common.field.service.FieldDefService;
import com.college.growth.common.profile.entity.ArcProfile;
import com.college.growth.common.profile.entity.ArcProfileItem;
import com.college.growth.common.student.service.StudentSyncService;
import com.college.growth.common.util.TextUtils;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 建档物化：把学生主数据里 SIS 来源的字段一次性写进 {@code arc_profile_item}。
 *
 * <p><b>为什么必须有这一步</b>：导入与批量建档只建壳（{@code stu_student}、{@code sys_user}、
 * {@code arc_profile}），而档案侧的字段值只存在 {@code arc_profile_item}——详情、完成度、
 * 审核前置校验、导出、变更日志全都只读这一张表，没有任何读时会回查主数据的兜底。
 * 少了这一步，学生导入成功后首次打开基本信息是整页空白，完成度恒为 0，
 * 学生一提交就被「请退回补填」拦下，看起来像「没导进来」或「没权限看」。</p>
 *
 * <p><b>为什么只调 {@code fillAbsent}</b>：导入的对象是新建档案，理论上字段全空；
 * 但补报、重复建档、回填等场景会撞上已有值，此时唯一正确的语义是「只补空、不覆盖」。
 * 需要按主数据强制覆盖时走 {@code BasicSectionServiceImpl#syncStudent} 的 {@code overwrite} 口径，
 * 不要在这里加 force 开关——两个入口混用会让「重新同步」误伤学生已确认的内容。</p>
 *
 * <p><b>为什么同时刷新完成度</b>：{@code arc_profile.completeness} 是冗余列，待审列表、
 * 看板都按它展示。物化写了字段值却不刷新，辅导员看到的仍是 0%，与本类的目的自相矛盾。</p>
 *
 * <p><b>事务约定</b>：字段写入、变更日志与完成度刷新必须同生同灭。单参入口
 * {@link #materialize(ArcProfile)} 自带事务；双参入口 {@link #materialize(ArcProfile, List)}
 * 假定调用方已在事务内（导入的逐行事务、批量建档的整批事务），既不再开事务，
 * 也不允许在没有事务的代码里直接调用——否则可能留下「字段已写、完成度没刷新」的半成品。</p>
 */
@Service
public class ProfileMaterializeService {

    private final StudentSyncService studentSyncService;

    private final ProfileCompletenessService completenessService;

    private final FieldDefService fieldDefService;

    private final ProfileItemService itemService;

    public ProfileMaterializeService(StudentSyncService studentSyncService,
                                     ProfileCompletenessService completenessService,
                                     FieldDefService fieldDefService,
                                     ProfileItemService itemService) {
        this.studentSyncService = studentSyncService;
        this.completenessService = completenessService;
        this.fieldDefService = fieldDefService;
        this.itemService = itemService;
    }

    /**
     * 单条便捷入口：自行加载字段定义。
     *
     * <p>带事务是为了让这个「看起来像通用 API」的入口被非事务代码调用时也保持原子性；
     * 已经在事务里的调用方（双参入口）会加入外层事务，不会重复开启。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public int materialize(ArcProfile profile) {
        if (profile == null || TextUtils.isBlank(profile.getSectionCode())) {
            return 0;
        }
        return materialize(profile, fieldDefService.listActive(profile.getSectionCode()));
    }

    /**
     * 用调用方已加载的字段定义物化。
     *
     * <p>批量建档最多 500 名学生 × 6 个板块，字段定义是静态配置，没必要每人每板块查一次，
     * 因此把 defs 开放为参数由调用方复用。</p>
     *
     * @return 实际写入的字段数；板块没有 SIS 字段时返回 0 且不查询字段值
     */
    public int materialize(ArcProfile profile, List<ArcFieldDef> defs) {
        if (profile == null || profile.getId() == null || defs == null || defs.isEmpty()) {
            return 0;
        }
        boolean hasSis = defs.stream().anyMatch(def ->
                StudentSyncService.SOURCE_SIS.equalsIgnoreCase(def.getSource())
                        && !TextUtils.isBlank(def.getSourceField()));
        if (!hasSis) {
            // 目前只有 BASIC 配了 SIS 字段；其余板块在这里早退，避免批次里多出两倍查询。
            return 0;
        }
        Map<String, ArcProfileItem> items = itemService.loadByProfile(profile.getId());
        int written = studentSyncService.fillAbsent(profile, defs, items);
        // 没写进任何字段就不刷新：新档案的完成度本来就是 0，这里再 update 一次只会
        // 多一条无意义的 UPDATE 并推进乐观锁版本，批量场景下是纯放大。
        if (written > 0) {
            // 用内存里的 items 刷新，不要再查一次库：同一事务内刚写完值，重查只是多一次往返。
            completenessService.refresh(profile, items);
        }
        return written;
    }
}
