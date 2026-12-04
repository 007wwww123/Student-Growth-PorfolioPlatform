package com.college.growth.common.context;

import com.college.growth.common.enums.UserRoleEnum;

/**
 * 当前请求的操作人。
 *
 * <p>三个概念必须分开看：{@code role}（基础角色）决定业务数据范围与字段级可见/可编辑，
 * 一行代码都不改；{@code sysAdmin}（系统管理位）决定是否出现「系统管理」菜单、能否调用
 * 系统管理接口；{@code superAdmin}（最高权限）决定能否授予/收回他人的系统管理位。
 * 系统管理位只加系统能力，不改变任何业务数据权限——学生持位后依然只能读写自己的档案。</p>
 *
 * @param userId    用户 ID；骨架期匿名请求为 0
 * @param role      角色，决定字段级可见与可编辑
 * @param tempGrant 管理员是否持有临时只读授权（审批通过后最长 4 小时）
 * @param sysAdmin  是否持系统管理位（读库为准，收回当轮请求即生效）
 * @param superAdmin 是否持最高权限（全系统唯一，可授予/收回/转交）
 */
public record CurrentUser(Long userId, UserRoleEnum role, boolean tempGrant,
                          boolean sysAdmin, boolean superAdmin) {

    /**
     * 兼容旧调用：只传角色与临时授权，两个能力位默认 false。
     *
     * <p>刻意不按 {@code role == ADMIN} 推导：管理员位是可收回的独立能力，
     * 一个已被收回的管理员账号与「从未持有」的账号必须走同一条代码路径。</p>
     */
    public CurrentUser(Long userId, UserRoleEnum role, boolean tempGrant) {
        this(userId, role, tempGrant, false, false);
    }

    /** 是否学生本人视角。 */
    public boolean isStudent() {
        return role == UserRoleEnum.STU;
    }

    /** 是否辅导员视角。 */
    public boolean isCounselor() {
        return role == UserRoleEnum.COU;
    }

    /** 是否查阅员视角（教务处 / 学院领导，全院只读）。 */
    public boolean isViewer() {
        return role == UserRoleEnum.VIEWER;
    }

    /** 管理员是否可读业务数据：必须持有临时授权。 */
    public boolean isAdminWithGrant() {
        return role == UserRoleEnum.ADMIN && tempGrant;
    }

    /**
     * 是否具备读取业务数据的资格。
     *
     * <p>查阅员天然具备只读资格，数据范围为全院（不限班级）；写操作由
     * {@code ViewerReadOnlyFilter} 与各业务 Service 双重拦截。</p>
     *
     * <p>系统管理位不参与这里：持位的学生仍然只按 {@code STU} 的范围读自己的档案。</p>
     */
    public boolean canReadBusinessData() {
        return isStudent() || isCounselor() || isAdminWithGrant() || isViewer();
    }

    /**
     * 是否具备系统管理能力。
     *
     * <p>用于「能否进入系统管理菜单 / 调用系统管理接口」的判定，替换原先散落的
     * {@code role == ADMIN}。它与业务数据权限正交，两者不可互相替代。</p>
     */
    public boolean canManageSystem() {
        return sysAdmin;
    }

    /**
     * 是否能授予/收回系统管理位、转交最高权限。
     *
     * <p>只有持最高权限的人本人可以，被授予者不行——否则一个学生把位传给自己人
     * 就等于绕过了唯一性约束。</p>
     */
    public boolean canGrantAdmin() {
        return superAdmin;
    }
}
