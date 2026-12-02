package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Payment;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.mapper.PaymentMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import com.zhibo.parking.mapper.ZoneMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class DashboardService {

    private final BizQueryMapper bizQueryMapper;
    private final ParkingRecordMapper parkingRecordMapper;
    private final VehicleMapper vehicleMapper;
    private final PaymentMapper paymentMapper;
    private final ZoneMapper zoneMapper;

    public DashboardService(BizQueryMapper bizQueryMapper,
                            ParkingRecordMapper parkingRecordMapper,
                            VehicleMapper vehicleMapper,
                            PaymentMapper paymentMapper,
                            ZoneMapper zoneMapper) {
        this.bizQueryMapper = bizQueryMapper;
        this.parkingRecordMapper = parkingRecordMapper;
        this.vehicleMapper = vehicleMapper;
        this.paymentMapper = paymentMapper;
        this.zoneMapper = zoneMapper;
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

        long inPark = parkingRecordMapper.selectCount(
                new LambdaQueryWrapper<ParkingRecord>().eq(ParkingRecord::getStatus, "in"));
        long resident = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>().eq(Vehicle::getVtype, "resident"));
        long tempVehicles = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>().eq(Vehicle::getVtype, "temp"));
        long blacklist = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>().eq(Vehicle::getBlacklist, 1));
        LocalDate today = LocalDate.now();
        long monthlyActive = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>()
                .eq(Vehicle::getMonthlyCard, 1)
                .isNotNull(Vehicle::getCardExpire)
                .ge(Vehicle::getCardExpire, today));
        long monthlyExpired = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>()
                .eq(Vehicle::getMonthlyCard, 1)
                .isNotNull(Vehicle::getCardExpire)
                .lt(Vehicle::getCardExpire, today));
        long monthPayments = paymentMapper.selectCount(
                new QueryWrapper<Payment>().apply("DATE_FORMAT(pay_time,'%Y-%m')=DATE_FORMAT(NOW(),'%Y-%m')"));
        double monthPaymentAmount = sumPaymentAmount();

        Map<String, Object> mix = MapNormalize.one(bizQueryMapper.todayFeeMix());
        Map<String, Object> debt = MapNormalize.one(bizQueryMapper.debtOverview());
        Map<String, Object> avg = MapNormalize.one(bizQueryMapper.todayAvgHours());
        int days = Math.max(today.getDayOfMonth(), 1);
        double avgDailyIncome = Math.round(monthIncome / days * 100.0) / 100.0;
        int usable = JsonMaps.toInt(spots.get("total")) - JsonMaps.toInt(spots.get("disabled"));
        int occupancyRate = usable <= 0 ? 0
                : (int) Math.round(JsonMaps.toInt(spots.get("occupied")) * 100.0 / usable);

        List<Map<String, Object>> zones = new ArrayList<>();
        for (Map<String, Object> row : MapNormalize.list(zoneMapper.listWithSpotCount())) {
            int spotCount = JsonMaps.toInt(row.get("spot_count"));
            int freeCount = JsonMaps.toInt(row.get("free_count"));
            zones.add(JsonMaps.of(
                    "id", row.get("id"),
                    "name", row.get("name"),
                    "spot_count", spotCount,
                    "free_count", freeCount,
                    "occupied", Math.max(spotCount - freeCount, 0)
            ));
        }

        data.put("todayParked", inPark);
        data.put("occupancyRate", occupancyRate);
        data.put("todayFee", JsonMaps.of(
                "paidCnt", JsonMaps.toInt(mix.get("paid_cnt")),
                "unpaidCnt", JsonMaps.toInt(mix.get("unpaid_cnt")),
                "freeCnt", JsonMaps.toInt(mix.get("free_cnt")),
                "unpaidAmount", round2(JsonMaps.toDouble(mix.get("unpaid_amount"))),
                "avgHours", round1(JsonMaps.toDouble(avg.get("avg_hours")))
        ));
        data.put("debts", JsonMaps.of(
                "plates", JsonMaps.toInt(debt.get("plates")),
                "cnt", JsonMaps.toInt(debt.get("cnt")),
                "total", round2(JsonMaps.toDouble(debt.get("total")))
        ));
        data.put("vehicleMix", JsonMaps.of(
                "resident", resident,
                "temp", tempVehicles,
                "blacklist", blacklist,
                "monthlyActive", monthlyActive,
                "monthlyExpired", monthlyExpired
        ));
        data.put("monthPayments", JsonMaps.of(
                "cnt", monthPayments,
                "amount", round2(monthPaymentAmount),
                "avgDailyIncome", avgDailyIncome
        ));
        data.put("zones", zones);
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

    private double sumPaymentAmount() {
        QueryWrapper<Payment> qw = new QueryWrapper<>();
        qw.select("IFNULL(SUM(amount),0) AS s")
                .apply("DATE_FORMAT(pay_time,'%Y-%m')=DATE_FORMAT(NOW(),'%Y-%m')");
        var rows = paymentMapper.selectMaps(qw);
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        return JsonMaps.toDouble(rows.get(0).get("s"));
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
