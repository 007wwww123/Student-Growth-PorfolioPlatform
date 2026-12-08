package com.college.growth.common.web;

import com.college.growth.common.context.CurrentUser;
import com.college.growth.common.context.UserContext;
import com.college.growth.common.log.service.AuditLogService;
import com.college.growth.common.result.Result;
import com.college.growth.common.result.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 查阅员只读网关。
 *
 * <p>查阅员（{@code VIEWER}，教务处 / 学院领导）可以读取全院学生档案并导出 Excel，
 * 但不能新增、编辑、删除或触发任何数据改动。仅在每个写接口里各写一次 {@code if} 难免遗漏，
 * 因此在鉴权之后统一拦截：</p>
 * <ol>
 *   <li>{@code GET / HEAD / OPTIONS} 一律放行（所有读接口）；</li>
 *   <li>仅额外放行少量「非业务写」的 POST：本人改密、登出、单人档案导出；</li>
 *   <li>其余 POST / PUT / PATCH / DELETE 返回 {@code EC-40303}，并写一条越权审计。</li>
 * </ol>
 *
 * <p>这是最后一道兜底，不是唯一一道：各业务 Service 仍会按角色判断
 * （字段可编辑位、审核权、数据范围），两层同时生效。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class ViewerReadOnlyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ViewerReadOnlyFilter.class);

    /** 查阅员可调用的非业务写 POST：改密、登出。 */
    private static final Set<String> ALLOWED_POST = Set.of("/auth/password", "/auth/logout");

    /** 单人档案 Excel 导出：会写导出任务记录，但不改学生数据，属于「支持导出」的能力。 */
    private static final Pattern EXPORT_CREATE = Pattern.compile("^/export/profiles/\\d+$");

    /** 站内通知已读标记：只改本人通知的阅读状态，不属于业务数据改动。 */
    private static final Pattern NOTIFICATION_READ =
            Pattern.compile("^/notifications/(read-all|\\d+/read)$");

    private final ObjectMapper objectMapper;

    private final AuditLogService auditLogService;

    public ViewerReadOnlyFilter(ObjectMapper objectMapper, AuditLogService auditLogService) {
        this.objectMapper = objectMapper;
        this.auditLogService = auditLogService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        CurrentUser user = UserContext.get();
        if (user == null || !user.isViewer()) {
            filterChain.doFilter(request, response);
            return;
        }

        String method = request.getMethod() == null ? "" : request.getMethod().toUpperCase(Locale.ROOT);
        String path = pathOf(request);
        if (isReadMethod(method) || isAllowedWrite(method, path)) {
            filterChain.doFilter(request, response);
            return;
        }

        log.warn("查阅员尝试写操作 userId={} {} {}", user.userId(), method, path);
        auditDeny(method, path);
        writeError(response, ResultCode.PERMISSION_DENIED, "查阅员为只读角色，不能执行该操作");
    }

    private boolean isReadMethod(String method) {
        return "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
    }

    private boolean isAllowedWrite(String method, String path) {
        if (!"POST".equals(method)) {
            return false;
        }
        return ALLOWED_POST.contains(path)
                || EXPORT_CREATE.matcher(path).matches()
                || NOTIFICATION_READ.matcher(path).matches();
    }

    /** 去掉 context-path（/api），只留业务路径。 */
    private String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            return uri.substring(context.length());
        }
        return uri;
    }

    private void auditDeny(String method, String path) {
        try {
            auditLogService.record(AuditLogService.BIZ_SECURITY, AuditLogService.TARGET_API, null,
                    null, null, null, AuditLogService.ACTION_DENY,
                    "越权尝试：查阅员为只读角色，" + method + " " + path + " 已拦截");
        } catch (Exception auditError) {
            log.warn("写查阅员越权审计失败 path={}", path, auditError);
        }
    }

    private void writeError(HttpServletResponse response, ResultCode code, String message)
            throws IOException {
        response.setStatus(code.getHttpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Result.failure(code, message));
    }
}
