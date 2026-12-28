package com.example.scheduler.common;

import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * 业务异常：携带 HTTP 状态码、业务错误码、可选错误字段和冻结问题清单。
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String field;
    private final List<?> issues;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null, null, null);
    }

    public ApiException(HttpStatus status, String code, String message, Throwable cause) {
        this(status, code, message, null, null, cause);
    }

    public ApiException(HttpStatus status, String code, String message, String field) {
        this(status, code, message, field, null, null);
    }

    public ApiException(HttpStatus status, String code, String message, String field, List<?> issues, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.field = field;
        this.issues = issues;
    }

    public static ApiException freezeFailed(List<?> issues) {
        return new ApiException(HttpStatus.CONFLICT, ErrorCodes.FREEZE_CHECK_FAILED,
                "冻结校验未通过，发现 " + issues.size() + " 项问题", null, issues, null);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getField() {
        return field;
    }

    public List<?> getIssues() {
        return issues;
    }
}