package com.college.growth.auth.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 当前登录用户。
 *
 * <p>只含前端渲染所需信息：角色决定菜单与按钮，studentId 决定学生端读哪一份档案。
 * 不含手机号、身份证等业务字段——那些仍走板块接口并按字段权限脱敏。</p>
 *
 * <p>{@code sysAdmin} / {@code superAdmin} 让前端决定是否渲染「系统管理」菜单与授权按钮；
 * 它们不是权限依据，服务端每个请求仍从数据库重新取值。</p>
 */
@Data
@AllArgsConstructor
public class UserVO {

    private Long userId;

    private String username;

    private String displayName;

    /** STU / COU / ADMIN。 */
    private String role;

    /** 角色中文名，前端展示用。 */
    private String roleLabel;

    /** 学生账号关联的学生 ID，其他角色为空。 */
    private Long studentId;

    /** 管理员是否持临时只读授权。 */
    private boolean tempGrant;

    /**
     * 是否必须先改密。
     *
     * <p>前端据此把用户锁在改密页；服务端由 {@code JwtAuthFilter} 二次拦截，
     * 不能只靠前端跳转。</p>
     */
    private boolean mustChangePassword;

    /** 是否持系统管理位：出现「系统管理」菜单、可调用系统管理接口。 */
    private boolean sysAdmin;

    /** 是否持最高权限：账号管理页出现授予/收回/转交按钮。 */
    private boolean superAdmin;
}
