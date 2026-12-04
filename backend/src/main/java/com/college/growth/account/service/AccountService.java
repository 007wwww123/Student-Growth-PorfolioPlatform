package com.college.growth.account.service;

import com.college.growth.account.dto.BatchOpenDTO;
import com.college.growth.account.dto.UserCreateDTO;
import com.college.growth.account.vo.AccountUserVO;
import com.college.growth.account.vo.BatchOpenResultVO;
import com.college.growth.account.vo.CreateAccountResultVO;
import com.college.growth.account.vo.ResetPasswordResultVO;
import com.college.growth.common.result.PageResult;

/** 账号管理：列表、开通、停用、重置密码、角色分配、批量开通、管理位授予/收回/转交。 */
public interface AccountService {

    PageResult<AccountUserVO> list(String role, Integer status, String keyword,
                                   long pageNum, long pageSize);

    CreateAccountResultVO create(UserCreateDTO dto);

    ResetPasswordResultVO resetPassword(Long userId, String newPassword);

    void updateStatus(Long userId, int status);

    void assignRole(Long userId, String role);

    BatchOpenResultVO batchOpen(BatchOpenDTO dto);

    /**
     * 授予 / 收回系统管理位。仅最高权限持有者可调用。
     *
     * <p>授予以 {@code sys_admin_granted_by/at} 记账；收回时清空这两个字段，
     * 但审计日志永久保留「谁在什么时候收回」。两者都会递增令牌版本，旧令牌立即失效。</p>
     */
    void grantSysAdmin(Long userId, boolean enabled);

    /**
     * 转交最高权限。仅最高权限持有者可调用。
     *
     * <p>同一事务内：原持有人两个位清零、接收方两个位打开，双方令牌版本各加一。
     * 全系统任意时刻至多一个 {@code super_admin}，转移必须是一次性的原子操作。</p>
     */
    void transferSuperAdmin(Long targetUserId);
}
