package com.xuelian.edumate.common;

/** 需求分析说明书定义的业务错误码。 */
public final class ErrorCodes {

    private ErrorCodes() {
    }

    public static final String AUTH_UNAUTHORIZED = "E-AUTH-401";
    public static final String AUTH_FORBIDDEN = "E-AUTH-403";
    public static final String AUTH_BAD_CREDENTIALS = "E-AUTH-001";
    public static final String AUTH_DISABLED = "E-AUTH-002";
    public static final String AUTH_DUPLICATE = "E-AUTH-003";

    public static final String PROF_INVALID = "E-PROF-001";
    public static final String PATH_EMPTY = "E-PATH-002";

    public static final String EXERCISE_NOT_FOUND = "E-EXER-001";
    public static final String ANSWER_INVALID = "E-ANS-001";
    public static final String ANSWER_DUPLICATE = "E-ANS-002";

    public static final String QA_TOO_LONG = "E-QA-001";
    public static final String QA_UPSTREAM = "E-QA-002";

    public static final String REC_NO_DATA = "E-REC-001";

    public static final String DASH_NO_DATA = "E-DASH-001";
    public static final String DASH_ILLEGAL_PARAM = "E-DASH-002";

    public static final String PREP_LLM_FAIL = "E-PREP-001";
    public static final String PREP_NOT_REVIEWED = "E-PREP-002";

    public static final String ETL_FORMAT = "E-ETL-001";
    public static final String ETL_SAMPLE_FAIL = "E-ETL-002";

    public static final String MOD_NOT_FOUND = "E-MOD-001";
    public static final String MOD_DEGRADED = "E-MOD-002";

    public static final String ADM_DUPLICATE = "E-ADM-001";
    public static final String ADM_DEPENDENCY = "E-ADM-002";
    public static final String ADM_ILLEGAL_ROLE = "E-ADM-003";

    public static final String SYS_ERROR = "E-SYS-500";
}