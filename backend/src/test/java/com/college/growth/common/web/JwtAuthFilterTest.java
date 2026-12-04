package com.college.growth.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.college.growth.auth.entity.SysUser;
import com.college.growth.auth.mapper.SysUserMapper;
import com.college.growth.auth.service.JwtService;
import com.college.growth.auth.service.TokenBlacklistService;
import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 鉴权过滤器对「系统管理位」的处理。
 *
 * <p>两个刻意为之的设计在这里被固定下来：</p>
 * <ol>
 *   <li>管理位与最高权限<b>不写进令牌</b>，每次请求读库：收回权限后当轮请求即生效；</li>
 *   <li>授权变更会递增令牌版本，旧令牌下一次请求直接 401，不需要等自然过期。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private TokenBlacklistService blacklistService;

    @Mock
    private SysUserMapper userMapper;

    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        // 与生产一致：Result.timestamp 是 OffsetDateTime，需要 JSR-310 模块才能序列化
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        filter = new JwtAuthFilter(jwtService, blacklistService, objectMapper, userMapper);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("持位学生：过滤器把 sysAdmin 读进当前用户，角色仍是 STU")
    void readsSysAdminFlagFromDatabase() throws Exception {
        SysUser user = student();
        user.setSysAdmin(1);
        user.setSuperAdmin(0);
        when(jwtService.parse(anyString())).thenReturn(claims(3, false));
        when(userMapper.selectById(1001L)).thenReturn(user);

        AtomicReference<CurrentUser> seen = new AtomicReference<>();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("/account/users"), response, capture(seen));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().role()).isEqualTo(UserRoleEnum.STU);
        assertThat(seen.get().canManageSystem()).isTrue();
        assertThat(seen.get().canGrantAdmin()).isFalse();
        // 管理位不改变业务数据范围：学生仍然只能读自己
        assertThat(seen.get().isStudent()).isTrue();
    }

    /**
     * 收回管理位后旧令牌必须失效：库里 token_version 已经 +1，令牌里还是旧值。
     *
     * <p>这就是验收里「收回后立刻失效」的服务端依据，不依赖前端刷新或重新登录。</p>
     */
    @Test
    @DisplayName("令牌版本落后（如刚被收回管理位）：401 EC-40101，不进入 Controller")
    void staleTokenVersionIsRejected() throws Exception {
        SysUser user = student();
        user.setSysAdmin(0);
        user.setTokenVersion(4);
        when(jwtService.parse(anyString())).thenReturn(claims(3, false));
        when(userMapper.selectById(1001L)).thenReturn(user);

        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<CurrentUser> seen = new AtomicReference<>();

        filter.doFilter(request("/account/users"), response, capture(seen));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("EC-40101");
        assertThat(seen.get()).isNull();
        verify(blacklistService).isRevoked(anyString());
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("Authorization", "Bearer fake-token");
        return request;
    }

    private FilterChain capture(AtomicReference<CurrentUser> seen) {
        return (req, res) -> seen.set(UserContext.get());
    }

    private JwtService.Claims claims(int tokenVersion, boolean mustChangePassword) {
        Instant now = Instant.now();
        return new JwtService.Claims(1001L, UserRoleEnum.STU, false, tokenVersion,
                mustChangePassword, "李明", "jti-1", now, now.plusSeconds(3600));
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
        user.setTokenVersion(3);
        user.setMustChangePassword(0);
        return user;
    }
}
