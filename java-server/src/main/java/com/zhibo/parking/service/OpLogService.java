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
        try {
            OpLog row = new OpLog();
            row.setUsername(username);
            row.setAction(action);
            String text = detail == null ? "" : detail;
            row.setDetail(text.length() > 490 ? text.substring(0, 490) : text);
            opLogMapper.insert(row);
        } catch (Exception ignored) {
            // 日志失败不影响主流程
        }
    }
}
