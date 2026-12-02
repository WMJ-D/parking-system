package com.zhibo.parking.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.OpLog;
import com.zhibo.parking.mapper.OpLogMapper;
import com.zhibo.parking.service.OpLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/logs")
public class LogController {

    private final OpLogMapper opLogMapper;
    private final OpLogService opLogService;

    public LogController(OpLogMapper opLogMapper, OpLogService opLogService) {
        this.opLogMapper = opLogMapper;
        this.opLogService = opLogService;
    }

    @GetMapping
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : size;
        long total = opLogMapper.selectCount(null);
        QueryWrapper<OpLog> query = new QueryWrapper<>();
        query.select("id", "username", "action", "detail", "method", "path", "query_string",
                "response_code", "ip", "duration_ms", "status", "created_at");
        query.orderByDesc("id");
        query.last("LIMIT " + s + " OFFSET " + ((p - 1L) * s));
        return ApiResponse.ok(new PageData<>(MapNormalize.list(opLogMapper.selectMaps(query)), total));
    }

    @GetMapping("/{id}")
    public ApiResponse<OpLog> detail(@PathVariable Long id) {
        OpLog row = opLogService.findById(id);
        if (row == null) {
            throw new BizException("日志不存在");
        }
        return ApiResponse.ok(row);
    }
}
