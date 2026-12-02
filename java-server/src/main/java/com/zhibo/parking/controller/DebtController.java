package com.zhibo.parking.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.service.OpLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/debts")
public class DebtController {

    private final BizQueryMapper bizQueryMapper;
    private final ParkingRecordMapper parkingRecordMapper;
    private final OpLogService opLogService;

    public DebtController(BizQueryMapper bizQueryMapper,
                          ParkingRecordMapper parkingRecordMapper,
                          OpLogService opLogService) {
        this.bizQueryMapper = bizQueryMapper;
        this.parkingRecordMapper = parkingRecordMapper;
        this.opLogService = opLogService;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        return ApiResponse.ok(MapNormalize.list(bizQueryMapper.debtSummary()));
    }

    @PostMapping("/settle")
    public ApiResponse<Map<String, Object>> settle(@RequestBody(required = false) Map<String, Object> body) {
        Object plateObj = body == null ? null : body.get("plate_no");
        String plateNo = plateObj == null ? null : String.valueOf(plateObj).trim();
        if (plateNo == null || plateNo.isEmpty() || "null".equals(plateNo)) {
            throw new BizException("缺少车牌号");
        }
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("COUNT(*) AS cnt", "IFNULL(SUM(fee),0) AS total")
                .eq("plate_no", plateNo)
                .eq("status", "out")
                .eq("pay_status", "unpaid")
                .gt("fee", 0);
        List<Map<String, Object>> rows = parkingRecordMapper.selectMaps(qw);
        Map<String, Object> sum = rows == null || rows.isEmpty() ? Map.of() : rows.get(0);
        long cnt = JsonMaps.toLong(sum.get("cnt"));
        double total = JsonMaps.toDouble(sum.get("total"));
        if (cnt == 0) {
            throw new BizException("该车牌没有未缴记录");
        }
        LambdaUpdateWrapper<ParkingRecord> update = new LambdaUpdateWrapper<>();
        update.eq(ParkingRecord::getPlateNo, plateNo)
                .eq(ParkingRecord::getStatus, "out")
                .eq(ParkingRecord::getPayStatus, "unpaid")
                .gt(ParkingRecord::getFee, 0)
                .set(ParkingRecord::getPayStatus, "paid")
                .setSql("actual_fee = fee");
        parkingRecordMapper.update(null, update);
        opLogService.log(AuthContext.require().username(), "结清欠费", plateNo + " " + cnt + "笔 ¥" + total);
        return ApiResponse.ok(JsonMaps.of("cnt", cnt, "total", total));
    }

    @GetMapping("/detail")
    public ApiResponse<List<Map<String, Object>>> detail(@RequestParam(required = false) String plate_no) {
        return ApiResponse.ok(MapNormalize.list(bizQueryMapper.debtDetail(plate_no)));
    }
}
