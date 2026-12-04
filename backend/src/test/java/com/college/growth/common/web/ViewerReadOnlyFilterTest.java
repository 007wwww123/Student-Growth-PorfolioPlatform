package com.college.growth.common.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.enums.UserRoleEnum;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 查阅员只读网关单测。
 *
 * <p>钉死三件事：读请求放行；写请求 403 且写越权审计；导出与本人改密这类
 * 「非业务写」仍然可用。任何一条判错，都会让查阅员要么无法查阅，要么能改数据。</p>
 */
@ExtendWith(MockitoExtension.class)
class ViewerReadOnlyFilterTest {

    @Mock
    private AuditLogService auditLogService;

    private ViewerReadOnlyFilter filter;

    @BeforeEach
    void setUp() {
        filter = new ViewerReadOnlyFilter(
                new ObjectMapper().findAndRegisterModules(), auditLogService);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("查阅员读接口放行")
    void viewerCanRead() throws Exception {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/sections/basic/1001");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any(), any(), any());
        chain.getRequest();
    }

    @Test
    @DisplayName("查阅员写接口拒绝：403 EC-40303，并写越权审计")
    void viewerCannotWrite() throws Exception {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/org/colleges");
        request.setContextPath("/api");
        request.setRequestURI("/api/org/colleges");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(403, response.getStatus());
        assertEquals(ResultCode.PERMISSION_DENIED.getCode(), bodyCode(response));
        assertNull(chain.getRequest(), "被拦截的请求不应继续进入 Controller");
        verify(auditLogService).record(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("查阅员导出单人档案：POST 但属于允许的只读导出")
    void viewerCanExportProfile() throws Exception {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/export/profiles/1001");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("查阅员改密与登出：属于本人会话操作，放行")
    void viewerCanChangePasswordAndLogout() throws Exception {
        UserContext.set(new CurrentUser(9007L, UserRoleEnum.VIEWER, false));

        MockHttpServletResponse passwordResponse = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/auth/password"),
                passwordResponse, new MockFilterChain());
        assertEquals(200, passwordResponse.getStatus());

        MockHttpServletResponse logoutResponse = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("POST", "/auth/logout"),
                logoutResponse, new MockFilterChain());
        assertEquals(200, logoutResponse.getStatus());
    }

    @Test
    @DisplayName("辅导员写接口不受该网关影响")
    void counselorIsNotBlocked() throws Exception {
        UserContext.set(new CurrentUser(9001L, UserRoleEnum.COU, false));
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/sections/basic/1001");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(200, response.getStatus());
    }

    private String bodyCode(MockHttpServletResponse response) throws Exception {
        return new ObjectMapper().readTree(response.getContentAsString()).path("code").asText();
    }}
