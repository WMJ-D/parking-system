package com.zhibo.parking.service;

import com.zhibo.parking.entity.FeeRule;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Vehicle;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

@Service
public class FeeService {

    public record FeeResult(double fee, boolean free, double hours, String cardCoveredUntil) {
    }

    public double calcFee(double hours, FeeRule rule) {
        if (rule == null) {
            return 0;
        }
        double freeH = (rule.getFreeMinutes() == null ? 0 : rule.getFreeMinutes()) / 60.0;
        double price = rule.getPricePerHour() == null ? 0 : rule.getPricePerHour().doubleValue();
        double cap = rule.getDailyCap() == null ? 0 : rule.getDailyCap().doubleValue();
        double remaining = hours - freeH;
        if (remaining <= 0) {
            return 0;
        }
        double fullDays = Math.floor(remaining / 24);
        double remainder = remaining - fullDays * 24;
        return fullDays * cap + Math.min(Math.ceil(remainder) * price, cap);
    }

    public FeeResult computeParkingFee(ParkingRecord rec, Vehicle veh, FeeRule rule) {
        return computeParkingFee(rec, veh, rule, System.currentTimeMillis());
    }

    public FeeResult computeParkingFee(ParkingRecord rec, Vehicle veh, FeeRule rule, long now) {
        long entry = toMillis(rec.getEntryTime());
        double hours = (now - entry) / 3600000.0;
        double fee = calcFee(hours, rule);
        boolean free = false;
        String cardCoveredUntil = null;
        if (veh != null && Objects.equals(veh.getMonthlyCard(), 1) && veh.getCardExpire() != null) {
            long card = toMillis(veh.getCardExpire().atTime(23, 59, 59));
            if (card >= now) {
                fee = 0;
                free = true;
            } else if (card > entry) {
                fee = calcFee((now - card) / 3600000.0, rule);
                cardCoveredUntil = veh.getCardExpire() + " 23:59:59";
            }
        }
        return new FeeResult(roundMoney(fee), free, hours, cardCoveredUntil);
    }

    private static long toMillis(LocalDateTime time) {
        if (time == null) {
            return 0L;
        }
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static double roundMoney(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
