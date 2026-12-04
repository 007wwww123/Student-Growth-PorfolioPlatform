package com.college.growth.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.college.growth.auth.dto.LoginDTO;
import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.auth.vo.LoginVO;
import com.college.growth.auth.vo.UserVO;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.exception.BusinessException;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.result.ResultCode;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.Instant;
import java.time.LocalDateTime;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 登录流程：账号枚举、停用、密码错误、成功签发、会话与登出。 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private SysUserMapper userMapper;

    @Mock
    private PasswordHasher passwordHasher;

    @Mock
    private JwtService jwtService;

    @Mock
    private TokenBlacklistService blacklistService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private AuthService authService;

    static {
        // LambdaUpdateWrapper 在纯单测里需要表元数据，否则解析列名会抛 "can not find lambda cache"
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysUser.class);
    }

    @AfterEach
    void clearContext() {
        UserContext.clear();
    }

    private LoginDTO loginDTO() {
        LoginDTO dto = new LoginDTO();
        dto.setUsername("2024010101");
        dto.setPassword("Passw0rd!");
        return dto;
    }

    private SysUser student() {
        SysUser user = new SysUser();
        user.setId(1001L);
        user.setUsername("2024010101");
        user.setDisplayName("李明");
        user.setRole("STU");
        user.setStudentId(1001L);
        user.setTempGrant(0);
        user.setStatus(1);
        user.setPasswordHash("pbkdf2$120000$x$y");
        user.setTokenVersion(0);
        user.setMustChangePassword(0);
        user.setFailedLoginCount(0);
        return user;
    }

    @Test
    @DisplayName("账号不存在时返回统一的登录失败码，不暴露账号是否存在")
    void unknownUserFails() {
        when(userMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> authService.login(loginDTO()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.LOGIN_FAILED));
        // 仍然跑一次哈希，避免用响应时间判断账号是否存在
        verify(passwordHasher).matches(eq("Passw0rd!"), anyString());
    }

    @Test
    @DisplayName("停用账号返回 EC-40105")
    void disabledUserFails() {
        SysUser user = student();
        user.setStatus(0);
        when(userMapper.selectOne(any())).thenReturn(user);

        assertThatThrownBy(() -> authService.login(loginDTO()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.ACCOUNT_DISABLED));
        verify(jwtService, never()).issue(any());
    }

    @Test
    @DisplayName("密码错误返回 EC-40104")
    void wrongPasswordFails() {
        when(userMapper.selectOne(any())).thenReturn(student());
        when(passwordHasher.matches(anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginDTO()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.LOGIN_FAILED));
        verify(jwtService, never()).issue(any());
    }

    @Test
    @DisplayName("登录成功返回令牌与用户信息，并记录登录时间")
    void loginSuccess() {
        when(userMapper.selectOne(any())).thenReturn(student());
        when(passwordHasher.matches(anyString(), anyString())).thenReturn(true);
        when(jwtService.issue(any())).thenReturn("token-value");
        when(jwtService.getTtlSeconds()).thenReturn(28800L);

        LoginVO vo = authService.login(loginDTO());

        assertThat(vo.getToken()).isEqualTo("token-value");
        assertThat(vo.getTokenType()).isEqualTo("Bearer");
        assertThat(vo.getExpiresIn()).isEqualTo(28800L);
        assertThat(vo.getUser().getUserId()).isEqualTo(1001L);
        assertThat(vo.getUser().getRole()).isEqualTo("STU");
        assertThat(vo.getUser().getRoleLabel()).isEqualTo("学生");
        assertThat(vo.getUser().getStudentId()).isEqualTo(1001L);
        verify(userMapper).update(any(), any());
    }

    @Test
    @DisplayName("无上下文时 /me 返回 401")
    void meWithoutContext() {
        assertThatThrownBy(() -> authService.me())
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.UNAUTHORIZED));
    }

    @Test
    @DisplayName("令牌有效但账号已停用时 /me 失效")
    void meWithDisabledUser() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        SysUser user = student();
        user.setStatus(0);
        when(userMapper.selectById(1001L)).thenReturn(user);

        assertThatThrownBy(() -> authService.me())
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.UNAUTHORIZED));
    }

    @Test
    @DisplayName("连续第 5 次密码错误锁定账号，返回 EC-40103")
    void fifthFailureLocksAccount() {
        SysUser user = student();
        user.setFailedLoginCount(4);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(passwordHasher.matches(anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(loginDTO()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.ACCOUNT_LOCKED));
        verify(jwtService, never()).issue(any());
    }

    @Test
    @DisplayName("锁定期间密码正确同样拒绝，并提示解锁时间")
    void lockedAccountRejectsCorrectPassword() {
        SysUser user = student();
        user.setFailedLoginCount(5);
        user.setLockedUntil(LocalDateTime.now().plusMinutes(20));
        when(userMapper.selectOne(any())).thenReturn(user);

        assertThatThrownBy(() -> authService.login(loginDTO()))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    assertThat(((BusinessException) ex).getResultCode())
                            .isEqualTo(ResultCode.ACCOUNT_LOCKED);
                    assertThat(ex.getMessage()).contains("后重试");
                });
        // 锁定判定在密码校验之前，连哈希都不必算
        verify(passwordHasher, never()).matches(anyString(), anyString());
        verify(jwtService, never()).issue(any());
    }

    @Test
    @DisplayName("锁定期已过：清零后允许用正确密码登录")
    void expiredLockAllowsLogin() {
        SysUser user = student();
        user.setFailedLoginCount(5);
        user.setLockedUntil(LocalDateTime.now().minusMinutes(1));
        when(userMapper.selectOne(any())).thenReturn(user);
        when(passwordHasher.matches(anyString(), anyString())).thenReturn(true);
        when(jwtService.issue(any())).thenReturn("token-value");
        when(jwtService.getTtlSeconds()).thenReturn(28800L);

        LoginVO vo = authService.login(loginDTO());

        assertThat(vo.getToken()).isEqualTo("token-value");
        verify(jwtService).issue(any());
    }

    @Test
    @DisplayName("首次登录未改密：登录成功但标记 mustChangePassword")
    void loginMarksForcedPasswordChange() {
        SysUser user = student();
        user.setMustChangePassword(1);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(passwordHasher.matches(anyString(), anyString())).thenReturn(true);
        when(jwtService.issue(any())).thenReturn("token-value");
        when(jwtService.getTtlSeconds()).thenReturn(28800L);

        LoginVO vo = authService.login(loginDTO());

        assertThat(vo.isMustChangePassword()).isTrue();
        assertThat(vo.getUser().isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("改密：原密码不正确返回 EC-42206，令牌不变")
    void changePasswordRejectsWrongOldPassword() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        when(userMapper.selectById(1001L)).thenReturn(student());
        when(passwordHasher.matches("WrongPass1!", "pbkdf2$120000$x$y")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword("WrongPass1!", "NewPass1!"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.PASSWORD_INCORRECT));
        verify(jwtService, never()).issue(any());
    }

    @Test
    @DisplayName("改密：新密码强度不足返回 EC-42204，并列出未满足项")
    void changePasswordRejectsWeakPassword() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        when(userMapper.selectById(1001L)).thenReturn(student());
        when(passwordHasher.matches("Passw0rd!", "pbkdf2$120000$x$y")).thenReturn(true);

        assertThatThrownBy(() -> authService.changePassword("Passw0rd!", "abc12345"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    assertThat(((BusinessException) ex).getResultCode())
                            .isEqualTo(ResultCode.PASSWORD_WEAK);
                    assertThat(ex.getMessage()).contains("当前满足 2 类");
                });
    }

    @Test
    @DisplayName("改密成功：版本号加一、清除强制改密位，并签发新令牌")
    void changePasswordSucceeds() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false));
        SysUser user = student();
        user.setMustChangePassword(1);
        user.setTokenVersion(3);
        when(userMapper.selectById(1001L)).thenReturn(user);
        when(passwordHasher.matches("Passw0rd!", "pbkdf2$120000$x$y")).thenReturn(true);
        when(passwordHasher.matches("NewPass1!", "pbkdf2$120000$x$y")).thenReturn(false);
        when(passwordHasher.hash("NewPass1!")).thenReturn("HASHED-NEW");
        when(jwtService.issue(any())).thenReturn("new-token");
        when(jwtService.getTtlSeconds()).thenReturn(28800L);

        LoginVO vo = authService.changePassword("Passw0rd!", "NewPass1!");

        assertThat(vo.getToken()).isEqualTo("new-token");
        assertThat(vo.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo("HASHED-NEW");
        assertThat(user.getTokenVersion()).isEqualTo(4);
        assertThat(user.getMustChangePassword()).isZero();
        verify(userMapper).update(any(), any());
        verify(auditLogService).record(AuditLogService.BIZ_ACCOUNT, AuditLogService.TARGET_USER,
                1001L, null, null, null, AuditLogService.ACTION_UPDATE, "修改本人密码");
    }

    /**
     * 授予后重新登录：/auth/me 与登录响应都带 sysAdmin=true，基础角色保持学生不变。
     *
     * <p>这正是「学生持位」的入口：前端靠这两个布尔决定是否渲染系统管理菜单，
     * 靠 role 决定他能编辑谁的档案。</p>
     */
    @Test
    @DisplayName("学生持系统管理位：/auth/me 返回 sysAdmin=true 且角色仍是 STU")
    void meExposesSysAdminFlagWithoutChangingRole() {
        UserContext.set(new CurrentUser(1001L, UserRoleEnum.STU, false, true, false));
        SysUser user = student();
        user.setSysAdmin(1);
        user.setSuperAdmin(0);
        when(userMapper.selectById(1001L)).thenReturn(user);

        UserVO vo = authService.me();

        assertThat(vo.isSysAdmin()).isTrue();
        assertThat(vo.isSuperAdmin()).isFalse();
        assertThat(vo.getRole()).isEqualTo("STU");
        assertThat(vo.getRoleLabel()).isEqualTo("学生");
        assertThat(vo.isTempGrant()).isFalse();
    }

    @Test
    @DisplayName("登出把 jti 写入吊销名单")
    void logoutRevokesToken() {
        JwtService.Claims claims = new JwtService.Claims(1001L, UserRoleEnum.STU, false, 0, false,
                "李明", "jti-1", Instant.now(), Instant.now().plusSeconds(3600));
        when(jwtService.parse("token-value")).thenReturn(claims);
        when(jwtService.remainingSeconds(claims)).thenReturn(3600L);

        authService.logout("token-value");

        verify(blacklistService).revoke("jti-1", 3600L);
    }

    @Test
    @DisplayName("登出时令牌已失效不报错")
    void logoutWithInvalidTokenIsSilent() {
        when(jwtService.parse("bad")).thenThrow(new JwtService.JwtException("签名不合法", false));

        authService.logout("bad");

        verify(blacklistService, never()).revoke(anyString(), anyLong());
    }
}
