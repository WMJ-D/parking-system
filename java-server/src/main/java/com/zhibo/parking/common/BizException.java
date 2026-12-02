package com.zhibo.parking.common;

/**
 * 业务失败：HTTP 200 + { code: 1, msg, data }
 */
public class BizException extends RuntimeException {

    private final Object data;

    public BizException(String message) {
        this(message, null);
    }

    public BizException(String message, Object data) {
        super(message);
        this.data = data;
    }

    public Object getData() {
        return data;
    }
}
