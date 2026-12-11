package com.xuelian.edumate.common;

/** 统一响应体：{ code, message, data, errorCode }。code=0 表示成功。 */
public record ApiResult(int code, String message, Object data, String errorCode) {

    public static ApiResult ok(Object data) {
        return new ApiResult(0, "ok", data, null);
    }

    public static ApiResult ok() {
        return new ApiResult(0, "ok", null, null);
    }

    public static ApiResult fail(String errorCode, String message, int code) {
        return new ApiResult(code, message, null, errorCode);
    }
}