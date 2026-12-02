package com.zhibo.parking.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.entity.Zone;
import com.zhibo.parking.mapper.ZoneMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.service.OpLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/zones")
public class ZoneController {

    private final ZoneMapper zoneMapper;
    private final OpLogService opLogService;

    public ZoneController(ZoneMapper zoneMapper, OpLogService opLogService) {
        this.zoneMapper = zoneMapper;
        this.opLogService = opLogService;
    }

    @GetMapping
    public ApiResponse<List<Zone>> list() {
        AuthContext.require();
        List<Zone> rows = zoneMapper.selectList(new LambdaQueryWrapper<Zone>().orderByAsc(Zone::getId));
        return ApiResponse.ok(rows);
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Object nameVal = payload.get("name");
        if (nameVal == null || String.valueOf(nameVal).trim().isEmpty()) {
            throw new BizException("分区名称必填");
        }
        String name = String.valueOf(nameVal);
        Object remarkVal = payload.get("remark");
        Zone row = new Zone();
        row.setName(name);
        row.setRemark(remarkVal == null ? "" : String.valueOf(remarkVal));
        zoneMapper.insert(row);
        opLogService.log(AuthContext.require().username(), "新增分区", name);
        return ApiResponse.ok(JsonMaps.of("id", row.getId()));
    }
}
