package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class VehicleService {

    private final VehicleMapper vehicleMapper;
    private final ParkingRecordMapper parkingRecordMapper;
    private final OpLogService opLogService;

    public VehicleService(VehicleMapper vehicleMapper,
                          ParkingRecordMapper parkingRecordMapper,
                          OpLogService opLogService) {
        this.vehicleMapper = vehicleMapper;
        this.parkingRecordMapper = parkingRecordMapper;
        this.opLogService = opLogService;
    }

    public PageData<Map<String, Object>> list(String keyword, String vtype, String monthly, String blacklist,
                                              String page, String size) {
        int[] ps = pageSize(page, size);
        LambdaQueryWrapper<Vehicle> countQw = buildListWrapper(keyword, vtype, monthly, blacklist);
        long total = vehicleMapper.selectCount(countQw);
        LambdaQueryWrapper<Vehicle> listQw = buildListWrapper(keyword, vtype, monthly, blacklist);
        listQw.last("LIMIT " + ps[1] + " OFFSET " + ((ps[0] - 1) * ps[1]));
        List<Vehicle> rows = vehicleMapper.selectList(listQw);
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        for (Vehicle row : rows) {
            list.add(toMap(row));
        }
        return new PageData<>(list, total);
    }

    public void create(Map<String, Object> body, String username) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Object plateNoVal = payload.get("plate_no");
        Object ownerNameVal = payload.get("owner_name");
        if (isBlank(plateNoVal) || isBlank(ownerNameVal)) {
            throw new BizException("车牌号和车主姓名必填");
        }
        boolean monthly = jsTruthy(payload.get("monthly_card"));
        Vehicle row = new Vehicle();
        row.setPlateNo(String.valueOf(plateNoVal));
        row.setOwnerName(String.valueOf(ownerNameVal));
        row.setPhone(strOrEmpty(payload.get("phone")));
        row.setHouseNo(strOrEmpty(payload.get("house_no")));
        String vtype = strOrNull(payload.get("vtype"));
        row.setVtype(vtype == null ? "resident" : vtype);
        row.setMonthlyCard(monthly ? 1 : 0);
        row.setCardExpire(monthly ? parseDate(payload.get("card_expire")) : null);
        try {
            vehicleMapper.insert(row);
        } catch (DuplicateKeyException error) {
            throw new BizException("该车牌已存在");
        } catch (DataAccessException error) {
            throw new BizException("创建失败");
        }
        opLogService.log(username, "新增车辆", row.getPlateNo());
    }

    public void updateBlacklist(long id, Map<String, Object> body, String username) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Vehicle cur = vehicleMapper.selectById(id);
        if (cur == null) {
            throw new BizException("车辆不存在");
        }
        boolean black = jsTruthy(payload.get("blacklist"));
        if (black) {
            ParkingRecord inRec = parkingRecordMapper.findInByPlate(cur.getPlateNo());
            if (inRec != null) {
                throw new BizException("该车辆在场内，请先办理出场后再拉黑");
            }
        }
        String reason = strOrNull(payload.get("reason"));
        String storedReason = black ? (reason == null ? "未填写" : reason) : "";
        vehicleMapper.update(null, new LambdaUpdateWrapper<Vehicle>()
                .eq(Vehicle::getId, id)
                .set(Vehicle::getBlacklist, black ? 1 : 0)
                .set(Vehicle::getBlacklistReason, storedReason));
        opLogService.log(username, black ? "车辆拉黑" : "移出黑名单",
                cur.getPlateNo() + " " + (reason == null ? "" : reason));
    }

    public void update(long id, Map<String, Object> body, String username) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Vehicle cur = vehicleMapper.selectById(id);
        if (cur == null) {
            throw new BizException("车辆不存在");
        }
        String plateNo = payload.get("plate_no") != null ? String.valueOf(payload.get("plate_no")) : cur.getPlateNo();
        String ownerName = payload.get("owner_name") != null ? String.valueOf(payload.get("owner_name")) : cur.getOwnerName();
        String phone = payload.get("phone") != null ? String.valueOf(payload.get("phone")) : cur.getPhone();
        String houseNo = payload.get("house_no") != null ? String.valueOf(payload.get("house_no")) : cur.getHouseNo();
        String vtype = payload.get("vtype") != null ? String.valueOf(payload.get("vtype")) : cur.getVtype();
        int monthly;
        if (payload.containsKey("monthly_card")) {
            monthly = jsTruthy(payload.get("monthly_card")) ? 1 : 0;
        } else {
            monthly = cur.getMonthlyCard() == null ? 0 : cur.getMonthlyCard();
        }
        LocalDate expire;
        if (monthly == 0) {
            expire = null;
        } else if (payload.get("card_expire") != null) {
            expire = parseDate(payload.get("card_expire"));
        } else {
            expire = cur.getCardExpire();
        }
        vehicleMapper.update(null, new LambdaUpdateWrapper<Vehicle>()
                .eq(Vehicle::getId, id)
                .set(Vehicle::getPlateNo, plateNo)
                .set(Vehicle::getOwnerName, ownerName)
                .set(Vehicle::getPhone, phone)
                .set(Vehicle::getHouseNo, houseNo)
                .set(Vehicle::getVtype, vtype)
                .set(Vehicle::getMonthlyCard, monthly)
                .set(Vehicle::getCardExpire, expire));
        opLogService.log(username, "修改车辆", plateNo);
    }

    public void delete(long id, String username) {
        Vehicle cur = vehicleMapper.selectById(id);
        if (cur != null) {
            ParkingRecord inRec = parkingRecordMapper.findInByPlate(cur.getPlateNo());
            if (inRec != null) {
                throw new BizException("该车辆在场内，不可删除");
            }
        }
        int affected = vehicleMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException("车辆不存在");
        }
        opLogService.log(username, "删除车辆", "ID:" + id);
    }

    private LambdaQueryWrapper<Vehicle> buildListWrapper(String keyword, String vtype, String monthly, String blacklist) {
        LambdaQueryWrapper<Vehicle> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isEmpty()) {
            qw.and(w -> w.like(Vehicle::getPlateNo, keyword)
                    .or().like(Vehicle::getOwnerName, keyword)
                    .or().like(Vehicle::getPhone, keyword)
                    .or().like(Vehicle::getHouseNo, keyword));
        }
        if (vtype != null && !vtype.isEmpty()) {
            qw.eq(Vehicle::getVtype, vtype);
        }
        if (monthly != null && !monthly.isEmpty()) {
            qw.eq(Vehicle::getMonthlyCard, JsonMaps.toInt(monthly));
        }
        if (blacklist != null && !blacklist.isEmpty()) {
            qw.eq(Vehicle::getBlacklist, JsonMaps.toInt(blacklist));
        }
        qw.orderByDesc(Vehicle::getId);
        return qw;
    }

    private static Map<String, Object> toMap(Vehicle row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", row.getId());
        map.put("plate_no", row.getPlateNo());
        map.put("owner_name", row.getOwnerName());
        map.put("phone", row.getPhone());
        map.put("house_no", row.getHouseNo());
        map.put("vtype", row.getVtype());
        map.put("monthly_card", row.getMonthlyCard());
        map.put("card_expire", MapNormalize.scalar(row.getCardExpire()));
        map.put("blacklist", row.getBlacklist());
        map.put("blacklist_reason", row.getBlacklistReason());
        map.put("created_at", MapNormalize.scalar(row.getCreatedAt()));
        return map;
    }

    private static int[] pageSize(String page, String size) {
        int p = JsonMaps.toInt(page);
        int s = JsonMaps.toInt(size);
        if (p <= 0) {
            p = 1;
        }
        if (s <= 0) {
            s = 10;
        }
        return new int[]{p, s};
    }

    private static boolean isBlank(Object value) {
        return value == null || String.valueOf(value).trim().isEmpty();
    }

    private static String strOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String strOrNull(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        return text.isEmpty() ? null : text;
    }

    private static LocalDate parseDate(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
            return null;
        }
        if (text.length() >= 10) {
            text = text.substring(0, 10);
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException error) {
            return null;
        }
    }

    private static boolean jsTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0D;
        }
        return !String.valueOf(value).isEmpty();
    }
}
