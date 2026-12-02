package com.zhibo.parking.service;

import com.zhibo.parking.entity.OpLog;
import com.zhibo.parking.mapper.OpLogMapper;
import org.springframework.stereotype.Service;

@Service
public class OpLogService {

    private final OpLogMapper opLogMapper;

    public OpLogService(OpLogMapper opLogMapper) {
        this.opLogMapper = opLogMapper;
    }

    public void log(String username, String action, String detail) {
        logAudit(username, action, detail, "", "", "", "", null, "", "", "", null, "");
    }

    public void logAudit(String username, String action, String detail, String method, String path,
                         String queryString, String requestBody, Integer responseCode, String responseBody,
                         String ip, String userAgent, Integer durationMs, String status) {
        try {
            OpLog row = new OpLog();
            row.setUsername(username == null ? "" : username);
            row.setAction(action == null ? "" : action);
            String text = detail == null ? "" : detail;
            row.setDetail(text.length() > 490 ? text.substring(0, 490) : text);
            row.setMethod(method == null ? "" : method);
            row.setPath(path == null ? "" : path);
            row.setQueryString(queryString == null ? "" : queryString);
            row.setRequestBody(requestBody);
            row.setResponseCode(responseCode);
            row.setResponseBody(responseBody);
            row.setIp(ip == null ? "" : ip);
            row.setUserAgent(userAgent == null ? "" : userAgent);
            row.setDurationMs(durationMs);
            row.setStatus(status == null ? "" : status);
            opLogMapper.insert(row);
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }

    public OpLog findById(Long id) {
        return opLogMapper.selectById(id);
    }
}
