package com.example.scheduler.config;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CSRF 令牌入口：匿名访问返回 401；登录后返回 token 与 headerName（X-CSRF-TOKEN）。
 * 客户端需保留本次响应的 JSESSIONID，提交写请求时同时携带该 Cookie 与 X-CSRF-TOKEN 头。
 */
@RestController
public class CsrfController {

    @GetMapping("/api/csrf")
    public Map<String, String> csrf(CsrfToken csrfToken) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("token", csrfToken.getToken());
        body.put("headerName", csrfToken.getHeaderName());
        return body;
    }
}