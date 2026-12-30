package com.example.scheduler.common;

/**
 * 错误码常量。错误响应体固定包含 code、message、requestId，按需附带 field 或 issues。
 */
public final class ErrorCodes {

    private ErrorCodes() {
    }

    public static final String UNAUTHORIZED = "UNAUTHORIZED";
    public static final String FORBIDDEN = "FORBIDDEN";

    public static final String INVALID_FIELD = "INVALID_FIELD";
    public static final String INVALID_REQUEST = "INVALID_REQUEST";

    public static final String TERM_NOT_FOUND = "TERM_NOT_FOUND";
    public static final String SECTION_NOT_FOUND = "SECTION_NOT_FOUND";

    public static final String DUPLICATE_SECTION_CODE = "DUPLICATE_SECTION_CODE";
    public static final String TERM_FROZEN = "TERM_FROZEN";
    public static final String TERM_NOT_FROZEN = "TERM_NOT_FROZEN";
    public static final String TERM_NOT_EDITABLE = "TERM_NOT_EDITABLE";

    public static final String REQUIRED_COHORT_MISSING = "REQUIRED_COHORT_MISSING";
    public static final String COHORT_NOT_FOUND = "COHORT_NOT_FOUND";
    public static final String ELECTIVE_COHORT_FORBIDDEN = "ELECTIVE_COHORT_FORBIDDEN";
    public static final String CAPACITY_BELOW_COHORT_SIZE = "CAPACITY_BELOW_COHORT_SIZE";
    public static final String DUPLICATE_CANDIDATE = "DUPLICATE_CANDIDATE";
    public static final String INVALID_CANDIDATE_SLOT = "INVALID_CANDIDATE_SLOT";

    public static final String FREEZE_CHECK_FAILED = "FREEZE_CHECK_FAILED";

    public static final String SOLVE_INFEASIBLE = "SOLVE_INFEASIBLE";
    public static final String SOLVE_RESULT_INVALID = "SOLVE_RESULT_INVALID";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
}