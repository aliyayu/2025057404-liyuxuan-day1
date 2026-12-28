package com.example.scheduler.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 请求编号过滤器：为每次请求生成独立编号 req-xxxxxxxx-NNNN。
 * 编号同时写入响应头 X-Request-Id、请求属性、MDC（日志 pattern [%X{requestId}]），
 * 通过 FilterRegistrationBean 注册为最高优先级，保证早于 Spring Security 执行，
 * 因而 401/403 等未进入控制器的响应也能拿到编号。
 */
@Component
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    public static final String ATTRIBUTE_NAME = "requestId";

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);
    private static final AtomicLong SEQUENCE = new AtomicLong(0);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = generateRequestId();
        MDC.put(MDC_KEY, requestId);
        request.setAttribute(ATTRIBUTE_NAME, requestId);
        response.setHeader(HEADER_NAME, requestId);
        long start = System.currentTimeMillis();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - start;
            log.info("request completed method={} uri={} status={} costMs={}",
                    request.getMethod(), request.getRequestURI(), response.getStatus(), cost);
            MDC.remove(MDC_KEY);
        }
    }

    private String generateRequestId() {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        long seq = SEQUENCE.incrementAndGet();
        return String.format("req-%s-%04d", random, seq % 10000);
    }

    /**
     * 从请求属性中读取请求编号；过滤器尚未执行时回退到 MDC，再回退到 "-"。
     */
    public static String currentRequestId(HttpServletRequest request) {
        Object attr = request == null ? null : request.getAttribute(ATTRIBUTE_NAME);
        if (attr != null) {
            return attr.toString();
        }
        String mdc = MDC.get(MDC_KEY);
        return mdc != null ? mdc : "-";
    }
}