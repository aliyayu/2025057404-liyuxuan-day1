package com.example.scheduler.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 已认证但被拒绝时的处理：统一返回 403 FORBIDDEN。
 * 通过 message 区分两类原因：
 * 1) CSRF 令牌缺失或无效（CsrfException）；
 * 2) 角色权限不足（例如教师、学生调用仅教务员可用的接口）。
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(RestAccessDeniedHandler.class);

    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        String requestId = RequestIdFilter.currentRequestId(request);
        boolean csrfFailure = accessDeniedException instanceof CsrfException;
        String message = csrfFailure
                ? "CSRF 令牌缺失或无效"
                : "权限不足：该接口仅允许教务员（ADMIN）访问";
        log.warn("forbidden requestId={} method={} uri={} reason={} detail={}",
                requestId, request.getMethod(), request.getRequestURI(),
                csrfFailure ? "CSRF_INVALID" : "ROLE_DENIED", accessDeniedException.getMessage());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = ApiError.of(ErrorCodes.FORBIDDEN, message, requestId);
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }
}