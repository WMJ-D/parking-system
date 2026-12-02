package com.zhibo.parking.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.OpLog;
import com.zhibo.parking.mapper.OpLogMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/logs")
public class LogController {

    private final OpLogMapper opLogMapper;

    public LogController(OpLogMapper opLogMapper) {
        this.opLogMapper = opLogMapper;
    }

    @GetMapping
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : size;
        long total = opLogMapper.selectCount(null);
        QueryWrapper<OpLog> query = new QueryWrapper<>();
        query.orderByDesc("id");
        query.last("LIMIT " + s + " OFFSET " + ((p - 1L) * s));
        return ApiResponse.ok(new PageData<>(MapNormalize.list(opLogMapper.selectMaps(query)), total));
    }
}
