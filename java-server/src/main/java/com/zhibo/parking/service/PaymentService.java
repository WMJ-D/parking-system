package com.zhibo.parking.service;

import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.FeeRule;
import com.zhibo.parking.entity.Payment;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.FeeRuleMapper;
import com.zhibo.parking.mapper.PaymentMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@Service
public class PaymentService {

    private final PaymentMapper paymentMapper;
    private final VehicleMapper vehicleMapper;
    private final FeeRuleMapper feeRuleMapper;
    private final BizQueryMapper bizQueryMapper;
    private final OpLogService opLogService;

    public PaymentService(PaymentMapper paymentMapper,
                          VehicleMapper vehicleMapper,
                          FeeRuleMapper feeRuleMapper,
                          BizQueryMapper bizQueryMapper,
                          OpLogService opLogService) {
        this.paymentMapper = paymentMapper;
        this.vehicleMapper = vehicleMapper;
        this.feeRuleMapper = feeRuleMapper;
        this.bizQueryMapper = bizQueryMapper;
        this.opLogService = opLogService;
    }

    public PageData<Map<String, Object>> list(int page, int size) {
        int p = page < 1 ? 1 : page;
        int s = size < 1 ? 10 : size;
        long total = paymentMapper.selectCount(null);
        int offset = (p - 1) * s;
        return new PageData<>(MapNormalize.list(bizQueryMapper.listPayments(s, offset)), total);
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        long vehicleId = JsonMaps.toLong(payload.get("vehicle_id"));
        int months = JsonMaps.toInt(payload.get("months"));
        if (vehicleId < 1 || months < 1) {
            throw new BizException("请选择车辆和续费月数");
        }
        Vehicle veh = vehicleMapper.selectById(vehicleId);
        if (veh == null) {
            throw new BizException("车辆不存在");
        }
        FeeRule rule = feeRuleMapper.findDefault();
        double monthly = (rule != null && rule.getMonthlyPrice() != null)
                ? rule.getMonthlyPrice().doubleValue() : 300;
        double amount = monthly * months;
        LocalDate today = LocalDate.now();
        LocalDate expire = veh.getCardExpire();
        LocalDate start = (expire != null && !expire.isBefore(today)) ? expire.plusDays(1) : today;
        LocalDate end = start.plusMonths(months);
        CurrentUser user = AuthContext.require();
        Object remarkObj = payload.get("remark");
        String remark = remarkObj == null ? "" : String.valueOf(remarkObj);

        Payment payment = new Payment();
        payment.setVehicleId(vehicleId);
        payment.setMonths(months);
        payment.setAmount(BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP));
        payment.setStartDate(start);
        payment.setEndDate(end);
        payment.setRemark(remark);
        payment.setOperator(user.name());
        paymentMapper.insert(payment);

        veh.setMonthlyCard(1);
        veh.setCardExpire(end);
        vehicleMapper.updateById(veh);

        opLogService.log(user.username(), "月卡续费", veh.getPlateNo() + " " + months + "个月 ¥" + amount);
        return JsonMaps.of("amount", amount, "end_date", end.format(DateTimeFormatter.ISO_LOCAL_DATE));
    }
}
