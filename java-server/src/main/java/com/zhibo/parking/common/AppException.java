package com.zhibo.parking.common;

/**
 * 需要按 HTTP 状态码返回的异常（401 / 403 / 500）
 */
public class AppException extends RuntimeException {

    private final int status;
    private final int code;

    public AppException(int status, String message) {
        this(status, status, message);
    }

    public AppException(int status, int code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int getStatus() {
        return status;
    }

    public int getCode() {
        return code;
    }
}
