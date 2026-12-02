package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.LoginLog;
import com.zhibo.parking.mapper.LoginLogMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class LoginLogService {

    private final LoginLogMapper loginLogMapper;

    public LoginLogService(LoginLogMapper loginLogMapper) {
        this.loginLogMapper = loginLogMapper;
    }

    public void record(String username, Long userId, String action, String status, String ip, String userAgent, String detail) {
        record(username, userId, action, status, ip, userAgent, detail, "", "", "", "", null, "", null);
    }

    public void record(String username, Long userId, String action, String status, String ip, String userAgent,
                       String detail, String method, String path, String queryString, String requestBody,
                       Integer responseCode, String responseBody, Integer durationMs) {
        try {
            LoginLog row = new LoginLog();
            row.setUsername(username == null ? "" : username);
            row.setUserId(userId);
            row.setAction(action);
            row.setStatus(status);
            row.setIp(ip == null ? "" : ip);
            row.setUserAgent(userAgent == null ? "" : userAgent);
            String text = detail == null ? "" : detail;
            row.setDetail(text.length() > 200 ? text.substring(0, 200) : text);
            row.setMethod(method == null ? "" : method);
            row.setPath(path == null ? "" : path);
            row.setQueryString(queryString == null ? "" : queryString);
            row.setRequestBody(requestBody);
            row.setResponseCode(responseCode);
            row.setResponseBody(responseBody);
            row.setDurationMs(durationMs);
            loginLogMapper.insert(row);
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }

    public LoginLog findById(Long id) {
        return loginLogMapper.selectById(id);
    }

    public PageData<Map<String, Object>> list(String username, String status, String action,
                                              String start, String end, Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : size;
        QueryWrapper<LoginLog> query = buildQuery(username, status, action, start, end);
        long total = loginLogMapper.selectCount(query);
        QueryWrapper<LoginLog> listQuery = buildQuery(username, status, action, start, end);
        listQuery.select("id", "username", "user_id", "action", "status", "ip", "user_agent", "detail",
                "method", "path", "query_string", "response_code", "duration_ms", "created_at");
        listQuery.orderByDesc("id");
        listQuery.last("LIMIT " + s + " OFFSET " + ((p - 1L) * s));
        return new PageData<>(MapNormalize.list(loginLogMapper.selectMaps(listQuery)), total);
    }

    public QueryWrapper<LoginLog> buildQuery(String username, String status, String action, String start, String end) {
        QueryWrapper<LoginLog> query = new QueryWrapper<>();
        if (username != null && !username.isBlank()) {
            query.like("username", username.trim());
        }
        if (status != null && !status.isBlank()) {
            query.eq("status", status.trim());
        }
        if (action != null && !action.isBlank()) {
            query.eq("action", action.trim());
        }
        if (start != null && !start.isBlank()) {
            query.ge("created_at", start.trim());
        }
        if (end != null && !end.isBlank()) {
            String to = end.trim();
            query.le("created_at", to.length() <= 10 ? to + " 23:59:59" : to);
        }
        return query;
    }
}
