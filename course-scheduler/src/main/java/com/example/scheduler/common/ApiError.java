package com.example.scheduler.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 统一错误响应体。示例：
 * {"code":"INVALID_FIELD","message":"容量必须大于零","requestId":"req-...","field":"capacity"}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiError {

    private final String code;
    private final String message;
    private final String requestId;
    private final String field;
    private final List<?> issues;

    private ApiError(String code, String message, String requestId, String field, List<?> issues) {
        this.code = code;
        this.message = message;
        this.requestId = requestId;
        this.field = field;
        this.issues = issues;
    }

    public static ApiError of(String code, String message, String requestId) {
        return new ApiError(code, message, requestId, null, null);
    }

    public static ApiError field(String code, String message, String requestId, String field) {
        return new ApiError(code, message, requestId, field, null);
    }

    public static ApiError withIssues(String code, String message, String requestId, List<?> issues) {
        return new ApiError(code, message, requestId, null, issues);
    }

    public static ApiError withIssuesIfPresent(String code, String message, String requestId, String field, List<?> issues) {
        if (issues != null && !issues.isEmpty()) {
            return withIssues(code, message, requestId, issues);
        }
        if (field != null) {
            return field(code, message, requestId, field);
        }
        return of(code, message, requestId);
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getField() {
        return field;
    }

    public List<?> getIssues() {
        return issues;
    }
}