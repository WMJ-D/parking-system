package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.Spot;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.SpotMapper;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class SpotService {

    private final SpotMapper spotMapper;
    private final BizQueryMapper bizQueryMapper;
    private final OpLogService opLogService;

    public SpotService(SpotMapper spotMapper, BizQueryMapper bizQueryMapper, OpLogService opLogService) {
        this.spotMapper = spotMapper;
        this.bizQueryMapper = bizQueryMapper;
        this.opLogService = opLogService;
    }

    public PageData<Map<String, Object>> list(String zoneId, String status, String keyword, String page, String size) {
        int[] ps = pageSize(page, size);
        int offset = (ps[0] - 1) * ps[1];
        long total = bizQueryMapper.countSpots(zoneId, status, keyword);
        List<Map<String, Object>> rows = MapNormalize.list(
                bizQueryMapper.listSpots(zoneId, status, keyword, ps[1], offset));
        return new PageData<>(rows, total);
    }

    public List<Map<String, Object>> mapAll() {
        return MapNormalize.list(bizQueryMapper.listSpotMap());
    }

    public void create(Map<String, Object> body, String username) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Object spotNoVal = payload.get("spot_no");
        Object zoneIdVal = payload.get("zone_id");
        if (isBlank(spotNoVal) || isBlank(zoneIdVal)) {
            throw new BizException("车位号和分区必填");
        }
        String spotNo = String.valueOf(spotNoVal);
        String stype = strOrNull(payload.get("stype"));
        if (stype == null) {
            stype = "temporary";
        }
        Spot row = new Spot();
        row.setSpotNo(spotNo);
        row.setZoneId(JsonMaps.toLong(zoneIdVal));
        row.setStype(stype);
        row.setStatus("free");
        row.setVehicleId(truthyId(payload.get("vehicle_id")));
        try {
            spotMapper.insert(row);
        } catch (DuplicateKeyException error) {
            throw new BizException("车位号已存在");
        } catch (DataAccessException error) {
            throw new BizException("创建失败");
        }
        opLogService.log(username, "新增车位", spotNo);
    }

    public void update(long id, Map<String, Object> body, String username) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        Spot cur = spotMapper.selectById(id);
        if (cur == null) {
            throw new BizException("车位不存在");
        }
        String newStatus = strOrNull(payload.get("status"));
        if (newStatus == null) {
            newStatus = cur.getStatus();
        }
        if ("free".equals(newStatus) && "occupied".equals(cur.getStatus())) {
            throw new BizException("车位有在场车辆，请先办理出场");
        }
        String spotNo = payload.get("spot_no") != null ? String.valueOf(payload.get("spot_no")) : cur.getSpotNo();
        Long zoneId = payload.get("zone_id") != null ? JsonMaps.toLong(payload.get("zone_id")) : cur.getZoneId();
        String stype = payload.get("stype") != null ? String.valueOf(payload.get("stype")) : cur.getStype();
        Long vehicleId = cur.getVehicleId();
        if (payload.containsKey("vehicle_id")) {
            vehicleId = truthyId(payload.get("vehicle_id"));
        }
        spotMapper.update(null, new LambdaUpdateWrapper<Spot>()
                .eq(Spot::getId, id)
                .set(Spot::getSpotNo, spotNo)
                .set(Spot::getZoneId, zoneId)
                .set(Spot::getStype, stype)
                .set(Spot::getStatus, newStatus)
                .set(Spot::getVehicleId, vehicleId));
        opLogService.log(username, "修改车位", payload.get("spot_no") == null ? "" : String.valueOf(payload.get("spot_no")));
    }

    public void delete(long id, String username) {
        Spot cur = spotMapper.selectById(id);
        if (cur == null) {
            throw new BizException("车位不存在");
        }
        if ("occupied".equals(cur.getStatus())) {
            throw new BizException("车位占用中，不可删除");
        }
        spotMapper.deleteById(id);
        opLogService.log(username, "删除车位", cur.getSpotNo());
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

    private static String strOrNull(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        return text.isEmpty() ? null : text;
    }

    private static Long truthyId(Object value) {
        if (!jsTruthy(value)) {
            return null;
        }
        long id = JsonMaps.toLong(value);
        return id == 0L ? null : id;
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
