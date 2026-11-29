package com.college.growth.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.college.growth.common.result.Result;
import com.college.growth.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理的分类校验。
 *
 * <p>重点是「调用方问题」不能被报成 500：无映射路径曾经落进兜底分支，
 * 返回 EC-50001「系统繁忙」，把前后端版本不一致误诊成服务故障。</p>
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("无映射路径返回 404 EC-40401，而不是 500 系统繁忙")
    void unknownPathReturns404() {
        ResponseEntity<Result<Void>> response =
                handler.handleNotFound(new NoResourceFoundException(HttpMethod.GET, "ledger/classes"));

        assertEquals(404, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(ResultCode.NOT_FOUND.getCode(), response.getBody().getCode());
        assertEquals("请求的资源不存在", response.getBody().getMessage());
    }

    @Test
    @DisplayName("请求方法不匹配返回 405 EC-40501")
    void methodNotAllowedReturns405() {
        ResponseEntity<Result<Void>> response =
                handler.handleMethodNotAllowed(new HttpRequestMethodNotSupportedException("POST"));

        assertEquals(405, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(ResultCode.METHOD_NOT_ALLOWED.getCode(), response.getBody().getCode());
    }

    @Test
    @DisplayName("业务异常仍按自身业务码返回，不被 404 分支截走")
    void businessExceptionKeepsOwnCode() {
        ResponseEntity<Result<Void>> response =
                handler.handleBusinessException(new BusinessException(ResultCode.DATA_SCOPE_DENIED));

        assertEquals(403, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("EC-40302", response.getBody().getCode());
    }

    @Test
    @DisplayName("真正的未知异常仍然返回 500 EC-50001")
    void unexpectedExceptionStillReturns500() {
        ResponseEntity<Result<Void>> response =
                handler.handleUnexpected(new IllegalStateException("boom"));

        assertEquals(500, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(ResultCode.SYSTEM_ERROR.getCode(), response.getBody().getCode());
    }
}
