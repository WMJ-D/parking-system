package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.mapper.BizQueryMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final BizQueryMapper bizQueryMapper;

    public ReportController(BizQueryMapper bizQueryMapper) {
        this.bizQueryMapper = bizQueryMapper;
    }

    @GetMapping("/income")
    public ApiResponse<Map<String, Object>> income(@RequestParam(required = false) String month) {
        String m = (month == null || month.isBlank())
                ? LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
                : month;
        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map<String, Object> row : MapNormalize.list(bizQueryMapper.incomeDaily(m))) {
            row.put("cnt", JsonMaps.toLong(row.get("cnt")));
            row.put("income", JsonMaps.toDouble(row.get("income")));
            daily.add(row);
        }
        Map<String, Object> sum = MapNormalize.one(bizQueryMapper.incomeSum(m));
        return ApiResponse.ok(JsonMaps.of(
                "month", m,
                "daily", daily,
                "total", JsonMaps.of(
                        "cnt", JsonMaps.toLong(sum.get("cnt")),
                        "income", JsonMaps.toDouble(sum.get("income")))));
    }
}
