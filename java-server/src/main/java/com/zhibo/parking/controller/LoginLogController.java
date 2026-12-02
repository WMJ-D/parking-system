package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.LoginLog;
import com.zhibo.parking.security.RequireAdmin;
import com.zhibo.parking.service.LoginLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/login-logs")
public class LoginLogController {

    private final LoginLogService loginLogService;

    public LoginLogController(LoginLogService loginLogService) {
        this.loginLogService = loginLogService;
    }

    @GetMapping
    @RequireAdmin
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String start,
            @RequestParam(required = false) String end,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(loginLogService.list(username, status, action, start, end, page, size));
    }

    @GetMapping("/{id}")
    @RequireAdmin
    public ApiResponse<LoginLog> detail(@PathVariable Long id) {
        LoginLog row = loginLogService.findById(id);
        if (row == null) {
            throw new BizException("日志不存在");
        }
        return ApiResponse.ok(row);
    }
}
