package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.FeeRule;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Spot;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.FeeRuleMapper;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.mapper.SpotMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

@Service
public class RecordService {

    private final ParkingRecordMapper parkingRecordMapper;
    private final SpotMapper spotMapper;
    private final VehicleMapper vehicleMapper;
    private final FeeRuleMapper feeRuleMapper;
    private final BizQueryMapper bizQueryMapper;
    private final FeeService feeService;
    private final OpLogService opLogService;

    public RecordService(ParkingRecordMapper parkingRecordMapper,
                         SpotMapper spotMapper,
                         VehicleMapper vehicleMapper,
                         FeeRuleMapper feeRuleMapper,
                         BizQueryMapper bizQueryMapper,
                         FeeService feeService,
                         OpLogService opLogService) {
        this.parkingRecordMapper = parkingRecordMapper;
        this.spotMapper = spotMapper;
        this.vehicleMapper = vehicleMapper;
        this.feeRuleMapper = feeRuleMapper;
        this.bizQueryMapper = bizQueryMapper;
        this.feeService = feeService;
        this.opLogService = opLogService;
    }

    public PageData<Map<String, Object>> list(String status, String keyword, String start, String end,
                                              int page, int size) {
        int p = page < 1 ? 1 : page;
        int s = size < 1 ? 10 : size;
        String statusArg = blankToNull(status);
        String keywordArg = blankToNull(keyword);
        String startArg = blankToNull(start);
        String endArg = blankToNull(end);
        if (endArg != null) {
            endArg = endArg + " 23:59:59";
        }
        int offset = (p - 1) * s;
        long total = bizQueryMapper.countRecords(statusArg, keywordArg, startArg, endArg);
        return new PageData<>(
                MapNormalize.list(bizQueryMapper.listRecords(statusArg, keywordArg, startArg, endArg, s, offset)),
                total);
    }

    @Transactional
    public Map<String, Object> entry(String plateNo) {
        if (plateNo == null || plateNo.isBlank()) {
            throw new BizException("请输入车牌号");
        }
        String plate = plateNo.trim();
        CurrentUser user = AuthContext.require();
        Vehicle veh = vehicleMapper.findByPlateNo(plate);
        if (veh == null) {
            throw new BizException("该车辆未登记，请先在车辆管理中登记", JsonMaps.of("needRegister", true));
        }
        if (Integer.valueOf(1).equals(veh.getBlacklist())) {
            opLogService.log(user.username(), "黑名单拦截", plate + " 拒绝入场");
            String reason = veh.getBlacklistReason() == null || veh.getBlacklistReason().isBlank()
                    ? "未填写" : veh.getBlacklistReason();
            throw new BizException("该车辆已被列入黑名单，禁止入场（原因：" + reason + "）",
                    JsonMaps.of("blocked", true));
        }
        if (parkingRecordMapper.findInByPlate(plate) != null) {
            throw new BizException("该车辆已在场内，请勿重复入场");
        }
        Spot spot = allocateSpot(plate, veh);
        if (spot == null) {
            throw new BizException("当前无空闲车位");
        }
        double debt = queryDebt(plate);
        try {
            LambdaUpdateWrapper<Spot> occupy = new LambdaUpdateWrapper<>();
            occupy.eq(Spot::getId, spot.getId()).set(Spot::getStatus, "occupied");
            spotMapper.update(null, occupy);

            ParkingRecord rec = new ParkingRecord();
            rec.setPlateNo(plate);
            rec.setSpotId(spot.getId());
            rec.setStatus("in");
            rec.setOperator(user.name());
            parkingRecordMapper.insert(rec);

            opLogService.log(user.username(), "车辆入场", plate + " -> " + spot.getSpotNo());
            return JsonMaps.of("recordId", rec.getId(), "spotNo", spot.getSpotNo(), "debt", debt);
        } catch (BizException error) {
            throw error;
        } catch (Exception error) {
            throw new BizException("入场失败");
        }
    }

    public Map<String, Object> fee(Long id) {
        ParkingRecord rec = parkingRecordMapper.selectById(id);
        if (rec == null || !"in".equals(rec.getStatus())) {
            throw new BizException("记录不存在或已出场");
        }
        Vehicle veh = vehicleMapper.findByPlateNo(rec.getPlateNo());
        FeeRule rule = feeRuleMapper.findDefault();
        FeeService.FeeResult calc = feeService.computeParkingFee(rec, veh, rule);
        return JsonMaps.of(
                "hours", Math.round(calc.hours() * 10) / 10.0,
                "fee", calc.fee(),
                "free", calc.free(),
                "cardCoveredUntil", calc.cardCoveredUntil(),
                "rule", rule,
                "vehicle", veh);
    }

    @Transactional
    public Map<String, Object> exit(Long id, Map<String, Object> body) {
        ParkingRecord rec = parkingRecordMapper.selectById(id);
        if (rec == null || !"in".equals(rec.getStatus())) {
            throw new BizException("记录不存在或已出场");
        }
        Vehicle veh = vehicleMapper.findByPlateNo(rec.getPlateNo());
        FeeRule rule = feeRuleMapper.findDefault();
        FeeService.FeeResult calc = feeService.computeParkingFee(rec, veh, rule);
        double fee = calc.fee();
        Map<String, Object> payload = body == null ? Map.of() : body;
        boolean unpaid = isTruthy(payload.get("unpaid"));
        double actual = unpaid ? 0 : (payload.get("actual_fee") != null
                ? JsonMaps.toDouble(payload.get("actual_fee")) : fee);
        String payStatus = (unpaid && fee > 0) ? "unpaid" : (actual > 0 ? "paid" : "free");
        CurrentUser user = AuthContext.require();
        try {
            LambdaUpdateWrapper<ParkingRecord> update = new LambdaUpdateWrapper<>();
            update.eq(ParkingRecord::getId, rec.getId())
                    .set(ParkingRecord::getStatus, "out")
                    .setSql("exit_time = NOW()")
                    .set(ParkingRecord::getFee, toMoney(fee))
                    .set(ParkingRecord::getActualFee, toMoney(actual))
                    .set(ParkingRecord::getPayStatus, payStatus);
            parkingRecordMapper.update(null, update);
            if (rec.getSpotId() != null) {
                LambdaUpdateWrapper<Spot> freeSpot = new LambdaUpdateWrapper<>();
                freeSpot.eq(Spot::getId, rec.getSpotId())
                        .eq(Spot::getStatus, "occupied")
                        .set(Spot::getStatus, "free");
                spotMapper.update(null, freeSpot);
            }
            opLogService.log(user.username(), "车辆出场", rec.getPlateNo() + " 收费 " + actual + " 元");
            return JsonMaps.of("fee", fee, "actual", actual);
        } catch (BizException error) {
            throw error;
        } catch (Exception error) {
            throw new BizException("出场失败");
        }
    }

    public void pay(Long id, Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        double actual = JsonMaps.toDouble(payload.get("actual_fee"));
        LambdaUpdateWrapper<ParkingRecord> update = new LambdaUpdateWrapper<>();
        update.eq(ParkingRecord::getId, id)
                .eq(ParkingRecord::getStatus, "in")
                .set(ParkingRecord::getPayStatus, "paid")
                .set(ParkingRecord::getActualFee, toMoney(actual));
        parkingRecordMapper.update(null, update);
        CurrentUser user = AuthContext.require();
        opLogService.log(user.username(), "预缴费", "记录ID:" + id);
    }

    private Spot allocateSpot(String plate, Vehicle veh) {
        Spot spot = spotMapper.findFreeFixedByPlate(plate);
        if (spot != null) {
            return spot;
        }
        String pref = "temp".equals(veh.getVtype()) ? "temporary" : "fixed";
        spot = spotMapper.findRandomFreeByType(pref);
        if (spot != null) {
            return spot;
        }
        return spotMapper.findRandomFree();
    }

    private double queryDebt(String plate) {
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("IFNULL(SUM(fee),0) AS debt")
                .eq("plate_no", plate)
                .eq("status", "out")
                .eq("pay_status", "unpaid");
        var rows = parkingRecordMapper.selectMaps(qw);
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        return JsonMaps.toDouble(rows.get(0).get("debt"));
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private static boolean isTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        String text = String.valueOf(value);
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private static BigDecimal toMoney(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }
}
