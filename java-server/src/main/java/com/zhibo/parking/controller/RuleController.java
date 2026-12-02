package com.zhibo.parking.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.entity.FeeRule;
import com.zhibo.parking.mapper.FeeRuleMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.service.OpLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rules")
public class RuleController {

    private final FeeRuleMapper feeRuleMapper;
    private final OpLogService opLogService;

    public RuleController(FeeRuleMapper feeRuleMapper, OpLogService opLogService) {
        this.feeRuleMapper = feeRuleMapper;
        this.opLogService = opLogService;
    }

    @GetMapping
    public ApiResponse<List<FeeRule>> list() {
        return ApiResponse.ok(feeRuleMapper.selectList(new QueryWrapper<FeeRule>().orderByAsc("id")));
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        LambdaUpdateWrapper<FeeRule> update = new LambdaUpdateWrapper<>();
        update.eq(FeeRule::getId, id)
                .set(FeeRule::getName, str(payload.get("name")))
                .set(FeeRule::getFreeMinutes, payload.get("free_minutes") == null ? null : JsonMaps.toInt(payload.get("free_minutes")))
                .set(FeeRule::getPricePerHour, decimal(payload.get("price_per_hour")))
                .set(FeeRule::getDailyCap, decimal(payload.get("daily_cap")))
                .set(FeeRule::getMonthlyPrice, decimal(payload.get("monthly_price")));
        feeRuleMapper.update(null, update);
        opLogService.log(AuthContext.require().username(), "修改收费规则", "ID:" + id);
        return ApiResponse.ok();
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static BigDecimal decimal(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue());
        }
        return new BigDecimal(String.valueOf(value));
    }
}
