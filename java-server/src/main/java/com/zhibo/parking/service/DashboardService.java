package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class DashboardService {

    private final BizQueryMapper bizQueryMapper;
    private final ParkingRecordMapper parkingRecordMapper;
    private final VehicleMapper vehicleMapper;

    public DashboardService(BizQueryMapper bizQueryMapper,
                            ParkingRecordMapper parkingRecordMapper,
                            VehicleMapper vehicleMapper) {
        this.bizQueryMapper = bizQueryMapper;
        this.parkingRecordMapper = parkingRecordMapper;
        this.vehicleMapper = vehicleMapper;
    }

    public Map<String, Object> overview() {
        Map<String, Object> spotRaw = MapNormalize.one(bizQueryMapper.spotStat());
        Map<String, Object> spots = JsonMaps.of(
                "total", JsonMaps.toInt(spotRaw.get("total")),
                "occupied", JsonMaps.toInt(spotRaw.get("occupied")),
                "free", JsonMaps.toInt(spotRaw.get("free")),
                "disabled", JsonMaps.toInt(spotRaw.get("disabled")));

        long todayIn = parkingRecordMapper.selectCount(
                new QueryWrapper<ParkingRecord>().apply("DATE(entry_time)=CURDATE()"));
        long todayOut = parkingRecordMapper.selectCount(
                new QueryWrapper<ParkingRecord>().apply("DATE(exit_time)=CURDATE()"));
        double todayIncome = sumActualFee("DATE(exit_time)=CURDATE()");
        double monthIncome = sumActualFee("DATE_FORMAT(exit_time,'%Y-%m')=DATE_FORMAT(NOW(),'%Y-%m')");

        List<Map<String, Object>> trend = new ArrayList<>();
        for (Map<String, Object> row : MapNormalize.list(bizQueryMapper.trend7d())) {
            row.put("income", JsonMaps.toDouble(row.get("income")));
            row.put("cnt", JsonMaps.toLong(row.get("cnt")));
            trend.add(row);
        }

        long vehicles = vehicleMapper.selectCount(null);
        long monthlyCards = vehicleMapper.selectCount(
                new LambdaQueryWrapper<Vehicle>().eq(Vehicle::getMonthlyCard, 1));

        Map<String, Object> fixed = JsonMaps.of("total", 0, "occupied", 0, "bound", 0);
        Map<String, Object> temporary = JsonMaps.of("total", 0, "occupied", 0);
        for (Map<String, Object> row : MapNormalize.list(bizQueryMapper.spotTypeStat())) {
            String stype = String.valueOf(row.get("stype"));
            if ("fixed".equals(stype)) {
                fixed = JsonMaps.of(
                        "total", JsonMaps.toInt(row.get("total")),
                        "occupied", JsonMaps.toInt(row.get("occupied")),
                        "bound", JsonMaps.toInt(row.get("bound")));
            } else if ("temporary".equals(stype)) {
                temporary = JsonMaps.of(
                        "total", JsonMaps.toInt(row.get("total")),
                        "occupied", JsonMaps.toInt(row.get("occupied")));
            }
        }
        int fixedTotal = JsonMaps.toInt(fixed.get("total"));
        int bindRate = fixedTotal == 0 ? 0
                : (int) Math.round(JsonMaps.toInt(fixed.get("bound")) * 100.0 / fixedTotal);

        Map<String, Object> data = JsonMaps.of();
        data.put("spots", spots);
        data.put("todayIn", todayIn);
        data.put("todayOut", todayOut);
        data.put("todayIncome", todayIncome);
        data.put("monthIncome", monthIncome);
        data.put("trend", trend);
        data.put("expireSoon", MapNormalize.list(bizQueryMapper.expireSoon()));
        data.put("vehicles", vehicles);
        data.put("monthlyCards", monthlyCards);
        data.put("longStay", MapNormalize.list(bizQueryMapper.longStay()));
        data.put("spotTypes", JsonMaps.of(
                "fixed", fixed,
                "temporary", temporary,
                "bindRate", bindRate));
        return data;
    }

    private double sumActualFee(String applySql) {
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("IFNULL(SUM(actual_fee),0) AS s")
                .eq("status", "out")
                .apply(applySql);
        var rows = parkingRecordMapper.selectMaps(qw);
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        return JsonMaps.toDouble(rows.get(0).get("s"));
    }
}
