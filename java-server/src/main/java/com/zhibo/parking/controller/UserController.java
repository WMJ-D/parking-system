package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.security.RequireAdmin;
import com.zhibo.parking.service.UserService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @RequireAdmin
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        return ApiResponse.ok(userService.list(page, size));
    }

    @PostMapping
    @RequireAdmin
    public ApiResponse<Void> create(@RequestBody(required = false) Map<String, Object> body) {
        userService.create(str(body, "username"), str(body, "password"), str(body, "name"), str(body, "role"));
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @RequireAdmin
    public ApiResponse<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/password")
    @RequireAdmin
    public ApiResponse<Void> resetPassword(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        userService.resetPassword(id, str(body, "newPassword"));
        return ApiResponse.ok();
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object value = body.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
