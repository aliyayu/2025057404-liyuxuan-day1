package com.example.scheduler.common;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Comparator;
import java.util.List;

/**
 * MVC 参数错误与业务异常的统一处理。
 * 所有响应都包含 code、message、requestId；字段错误附带 field，冻结失败附带 issues。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Bean Validation 失败。同一请求可能同时缺少多个必填字段（例如任务 1 只提交了 capacity 与 role），
     * 为保证响应稳定可复现，优先返回 capacity 字段的错误，其余情况按字段名字典序取第一个。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        return validationFailure(ex.getBindingResult(), request);
    }

    /**
     * 查询参数对象（@Valid SectionQuery）绑定或校验失败。
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ApiError> handleBind(BindException ex, HttpServletRequest request) {
        return validationFailure(ex.getBindingResult(), request);
    }

    /**
     * 查询参数类型不匹配（如 page=abc、weekday=x）。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String requestId = RequestIdFilter.currentRequestId(request);
        String field = ex.getName();
        String message = "参数格式不正确：" + field;
        log.warn("type mismatch requestId={} uri={} field={} value={}",
                requestId, request.getRequestURI(), field, ex.getValue());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiError.field(ErrorCodes.INVALID_FIELD, message, requestId, field));
    }

    private ResponseEntity<ApiError> validationFailure(BindingResult bindingResult, HttpServletRequest request) {
        String requestId = RequestIdFilter.currentRequestId(request);
        List<FieldError> fieldErrors = bindingResult.getFieldErrors();
        FieldError chosen = fieldErrors.stream()
                .filter(fe -> "capacity".equals(fe.getField()))
                .findFirst()
                .orElseGet(() -> fieldErrors.stream()
                        .min(Comparator.comparing(FieldError::getField))
                        .orElse(null));
        String field = chosen == null ? null : chosen.getField();
        String message = chosen == null ? "请求参数不合法" : chosen.getDefaultMessage();
        log.warn("validation failed requestId={} uri={} field={} message={}",
                requestId, request.getRequestURI(), field, message);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiError.field(ErrorCodes.INVALID_FIELD, message, requestId, field));
    }

    /**
     * 请求体不是合法 JSON 或缺失。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        String requestId = RequestIdFilter.currentRequestId(request);
        log.warn("unreadable request body requestId={} uri={} message={}",
                requestId, request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiError.of(ErrorCodes.INVALID_REQUEST, "请求体缺失或不是合法的 JSON", requestId));
    }

    /**
     * 业务异常：校验、唯一键冲突、冻结校验失败等。
     */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
        String requestId = RequestIdFilter.currentRequestId(request);
        log.warn("business error requestId={} code={} status={} message={} field={}",
                requestId, ex.getCode(), ex.getStatus().value(), ex.getMessage(), ex.getField());
        ApiError body = ApiError.withIssuesIfPresent(ex.getCode(), ex.getMessage(), requestId, ex.getField(), ex.getIssues());
        return ResponseEntity.status(ex.getStatus()).body(body);
    }

    /**
     * 未预期异常：保留真实原因到日志，响应不泄露堆栈。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
        String requestId = RequestIdFilter.currentRequestId(request);
        log.error("unexpected error requestId={} uri={}", requestId, request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiError.of(ErrorCodes.INTERNAL_ERROR, "服务器内部错误：" + ex.getMessage(), requestId));
    }
}