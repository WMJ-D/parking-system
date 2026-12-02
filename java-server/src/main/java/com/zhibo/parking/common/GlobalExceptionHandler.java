package com.zhibo.parking.common;

import com.zhibo.parking.service.AiService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ApiResponse<Object> handleBiz(BizException error) {
        return ApiResponse.fail(error.getMessage(), error.getData());
    }

    @ExceptionHandler(AiService.ChatError.class)
    public ApiResponse<Object> handleChat(AiService.ChatError error) {
        if (error.isNeedConfig()) {
            return ApiResponse.fail(error.getMessage(), Map.of("needConfig", true));
        }
        return ApiResponse.fail(error.getMessage());
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<Map<String, Object>> handleApp(AppException error) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", error.getCode());
        body.put("msg", error.getMessage());
        if (error.getStatus() == 401 && error.getMessage() != null && error.getMessage().contains("过期")) {
            body.put("expired", true);
        }
        HttpStatus status = HttpStatus.resolve(error.getStatus());
        if (status == null) {
            status = HttpStatus.BAD_REQUEST;
        }
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ApiResponse<Object> handleDuplicate(DuplicateKeyException error) {
        return ApiResponse.fail("数据已存在");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnknown(Exception error) {
        log.error("请求处理失败", error);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 500);
        body.put("msg", error.getMessage() == null ? "服务器内部错误" : error.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
