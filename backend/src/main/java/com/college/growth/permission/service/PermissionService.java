package com.college.growth.permission.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.result.ResultCode;
import com.college.growth.permission.entity.SysPermission;
import com.college.growth.permission.entity.SysRolePermission;
import com.college.growth.permission.mapper.SysPermissionMapper;
import com.college.growth.permission.mapper.SysRolePermissionMapper;
import com.college.growth.permission.vo.PermissionVO;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 权限点判定。
 *
 * <p>权限点与数据范围分两层：本服务只回答「这个角色有没有这个动作」，
 * 「本班 / 本人」的范围仍由各业务 Service 用 {@code StudentClassService} 判定。
 * 这样权限表可以集中维护，数据范围逻辑不会散落到权限码里。</p>
 *
 * <p>管理员临时授权不写入角色权限表，而是在判定时叠加一条只读权限，
 * 授权到期只需把 {@code temp_grant} 置 0，不需要改权限配置。</p>
 */
@Service
public class PermissionService {

    private static final Logger log = LoggerFactory.getLogger(PermissionService.class);

    /** 管理员临时授权额外获得的只读权限。 */
    public static final String TEMP_GRANT_READ = "archive:profile:read";

    /**
     * 持系统管理位额外获得的权限点。
     *
     * <p>只列「维护系统」的动作：组织架构、账号、字段与字典配置、导入、审计、
     * 临时授权、解冻审批、系统运维。刻意<b>不含</b> {@code archive:profile:read}、
     * {@code archive:profile:write}、{@code archive:change:read}、
     * {@code stat:completion:read}、{@code export:class:excel} 等业务数据权限：
     * 学生持位后仍按 {@code STU} 的 SELF 范围判权，读全院、审核、台账依旧被拒。</p>
     *
     * <p>为什么不直接复用 ADMIN 角色行：{@code sys_admin} 是可收回的独立位，
     * 而 {@code sys_role_permission} 绑定的是基础角色；把 ADMIN 的权限行抄给
     * STU 会让每个学生都拥有系统能力，收回时又得逐行回滚。</p>
     */
    private static final Set<String> SYSTEM_ADMIN_PERMISSIONS = Set.of(
            "org:college:manage",
            "org:major:manage",
            "org:class:manage",
            "org:class:read",
            "account:user:manage",
            "account:role:assign",
            "account:scope:manage",
            "config:field:manage",
            "config:field:read",
            "config:dict:manage",
            "config:dict:read",
            "config:param:manage",
            "import:student:execute",
            "import:rank:execute",
            "import:cert:verify",
            "audit:log:read",
            "audit:login:read",
            "grant:temp:request",
            "grant:temp:approve",
            "archive:profile:unlock",
            "system:task:manage");

    private final SysPermissionMapper permissionMapper;

    private final SysRolePermissionMapper rolePermissionMapper;

    public PermissionService(SysPermissionMapper permissionMapper,
                             SysRolePermissionMapper rolePermissionMapper) {
        this.permissionMapper = permissionMapper;
        this.rolePermissionMapper = rolePermissionMapper;
    }

    /** 当前用户是否具备某权限点。 */
    public boolean has(String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        CurrentUser user = UserContext.get();
        if (user.userId() == null || user.userId() <= 0 || user.role() == null) {
            return false;
        }
        if (scopesOf(user.role(), user.tempGrant()).containsKey(code)) {
            return true;
        }
        // 系统管理位是角色之上的叠加能力：基础角色给的权限点照旧，额外放开系统维护类动作
        return user.canManageSystem() && SYSTEM_ADMIN_PERMISSIONS.contains(code);
    }

    /** 没有权限时抛 EC-40303。 */
    public void require(String code) {
        if (!has(code)) {
            log.warn("权限不足 code={} userId={} role={}", code,
                    UserContext.get().userId(), UserContext.get().role());
            throw new BusinessException(ResultCode.PERMISSION_DENIED, "缺少权限：" + code);
        }
    }

    /** 返回某角色的权限点及数据范围（不含临时授权叠加）。 */
    public Map<String, String> scopesOf(UserRoleEnum role, boolean tempGrant) {
        Map<String, String> scopes = new HashMap<>();
        if (role == null) {
            return scopes;
        }
        List<SysRolePermission> grants = rolePermissionMapper.selectList(
                Wrappers.<SysRolePermission>lambdaQuery()
                        .eq(SysRolePermission::getRole, role.name()));
        for (SysRolePermission grant : grants) {
            scopes.put(grant.getPermissionCode(), grant.getScope());
        }
        if (role == UserRoleEnum.ADMIN && tempGrant) {
            scopes.putIfAbsent(TEMP_GRANT_READ, "ALL");
        }
        return scopes;
    }

    /** 当前用户的权限点清单（供前端按权限显示入口）。 */
    public List<PermissionVO> currentPermissions() {
        CurrentUser user = UserContext.get();
        Map<String, String> scopes = scopesOf(user.role(), user.tempGrant());
        if (user.canManageSystem()) {
            // 与 has() 保持同一口径：持位者的系统维护类权限点数据范围为 ALL
            for (String code : SYSTEM_ADMIN_PERMISSIONS) {
                scopes.put(code, "ALL");
            }
        }
        if (scopes.isEmpty()) {
            return List.of();
        }
        List<SysPermission> permissions = permissionMapper.selectList(
                Wrappers.<SysPermission>lambdaQuery()
                        .eq(SysPermission::getStatus, 1)
                        .in(SysPermission::getCode, scopes.keySet())
                        .orderByAsc(SysPermission::getModule)
                        .orderByAsc(SysPermission::getCode));
        List<PermissionVO> result = new ArrayList<>(permissions.size());
        for (SysPermission permission : permissions) {
            PermissionVO vo = toVO(permission);
            vo.setScope(scopes.get(permission.getCode()));
            result.add(vo);
        }
        return result;
    }

    /** 权限点字典（管理员维护授权时使用）。 */
    public List<PermissionVO> catalog() {
        return permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                        .eq(SysPermission::getStatus, 1)
                        .orderByAsc(SysPermission::getModule)
                        .orderByAsc(SysPermission::getCode))
                .stream().map(this::toVO).collect(Collectors.toList());
    }

    private PermissionVO toVO(SysPermission permission) {
        PermissionVO vo = new PermissionVO();
        vo.setCode(permission.getCode());
        vo.setName(permission.getName());
        vo.setModule(permission.getModule());
        vo.setDescription(permission.getDescription());
        return vo;
    }
}
