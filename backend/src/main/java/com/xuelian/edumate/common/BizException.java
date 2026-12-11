package com.xuelian.edumate.common;

import org.springframework.http.HttpStatus;

/** 业务异常：携带错误码（E-XXX-NNN）与 HTTP 状态。 */
public class BizException extends RuntimeException {

    private final String errorCode;
    private final HttpStatus status;

    public BizException(String errorCode, String message, HttpStatus status) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    public BizException(String errorCode, String message) {
        this(errorCode, message, HttpStatus.BAD_REQUEST);
    }

    public String errorCode() {
        return errorCode;
    }

    public HttpStatus status() {
        return status;
    }

    public static BizException badRequest(String errorCode, String message) {
        return new BizException(errorCode, message, HttpStatus.BAD_REQUEST);
    }

    public static BizException unauthorized(String message) {
        return new BizException(ErrorCodes.AUTH_UNAUTHORIZED, message, HttpStatus.UNAUTHORIZED);
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCodes.AUTH_FORBIDDEN, message, HttpStatus.FORBIDDEN);
    }

    public static BizException forbidden(String errorCode, String message) {
        return new BizException(errorCode, message, HttpStatus.FORBIDDEN);
    }

    public static BizException notFound(String errorCode, String message) {
        return new BizException(errorCode, message, HttpStatus.NOT_FOUND);
    }

    public static BizException timeout(String errorCode, String message) {
        return new BizException(errorCode, message, HttpStatus.GATEWAY_TIMEOUT);
    }
}