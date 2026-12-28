package com.example.scheduler.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 未认证入口：匿名访问或 HTTP Basic 凭据错误时返回 401 UNAUTHORIZED。
 * 在 Spring Security 过滤器链内完成，此时 RequestIdFilter 已执行，可拿到请求编号。
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final Logger log = LoggerFactory.getLogger(RestAuthenticationEntryPoint.class);

    private final ObjectMapper objectMapper;

    public RestAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        String requestId = RequestIdFilter.currentRequestId(request);
        log.warn("unauthorized requestId={} method={} uri={} reason={}",
                requestId, request.getMethod(), request.getRequestURI(), authException.getMessage());
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = ApiError.of(ErrorCodes.UNAUTHORIZED, "未认证：请先登录或提供有效的 HTTP Basic 凭据", requestId);
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }
}