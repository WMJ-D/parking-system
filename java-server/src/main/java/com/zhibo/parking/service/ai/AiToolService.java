package com.zhibo.parking.service.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.entity.FeeRule;
import com.zhibo.parking.entity.ParkingRecord;
import com.zhibo.parking.entity.Payment;
import com.zhibo.parking.entity.Spot;
import com.zhibo.parking.entity.SysUser;
import com.zhibo.parking.entity.Vehicle;
import com.zhibo.parking.entity.Zone;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.FeeRuleMapper;
import com.zhibo.parking.mapper.LoginLogMapper;
import com.zhibo.parking.mapper.OpLogMapper;
import com.zhibo.parking.mapper.ParkingRecordMapper;
import com.zhibo.parking.mapper.PaymentMapper;
import com.zhibo.parking.mapper.SpotMapper;
import com.zhibo.parking.mapper.SysUserMapper;
import com.zhibo.parking.mapper.VehicleMapper;
import com.zhibo.parking.mapper.ZoneMapper;
import com.zhibo.parking.security.CurrentUser;
import com.zhibo.parking.service.OpLogService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class AiToolService {

    public static final Map<String, String> TOOL_TITLES = Map.ofEntries(
            Map.entry("get_dashboard", "经营看板"),
            Map.entry("query_spots", "车位查询"),
            Map.entry("query_zones", "分区查询"),
            Map.entry("query_vehicles", "车辆查询"),
            Map.entry("query_records", "进出记录查询"),
            Map.entry("query_debts", "欠费查询"),
            Map.entry("query_income_report", "收入报表"),
            Map.entry("get_fee_rules", "收费规则"),
            Map.entry("query_payments", "月卡缴费记录"),
            Map.entry("query_logs", "操作日志"),
            Map.entry("query_login_logs", "登录日志"),
            Map.entry("query_users", "系统用户"),
            Map.entry("add_vehicle", "登记车辆"),
            Map.entry("vehicle_entry", "车辆入场"),
            Map.entry("vehicle_exit", "车辆出场"),
            Map.entry("renew_monthly_card", "月卡续费"),
            Map.entry("settle_debt", "结清欠费"),
            Map.entry("add_spot", "新增车位"),
            Map.entry("add_zone", "新增分区"),
            Map.entry("update_fee_rules", "修改收费规则"),
            Map.entry("navigate_page", "页面跳转"),
            Map.entry("export_income_report", "导出收入报表"),
            Map.entry("export_records", "导出进出记录"),
            Map.entry("export_logs", "导出操作日志"),
            Map.entry("export_login_logs", "导出登录日志")
    );

    private static final Map<String, String> PAGE_PATHS = Map.ofEntries(
            Map.entry("dashboard", "/dashboard"),
            Map.entry("spots", "/spots"),
            Map.entry("vehicles", "/vehicles"),
            Map.entry("records", "/records"),
            Map.entry("payments", "/payments"),
            Map.entry("debts", "/debts"),
            Map.entry("reports", "/reports"),
            Map.entry("rules", "/rules"),
            Map.entry("users", "/users"),
            Map.entry("logs", "/logs"),
            Map.entry("login-logs", "/login-logs")
    );

    private static final Map<String, String> PAGE_NAMES = Map.ofEntries(
            Map.entry("dashboard", "数据看板"),
            Map.entry("spots", "车位管理"),
            Map.entry("vehicles", "车辆管理"),
            Map.entry("records", "进出管理"),
            Map.entry("payments", "月卡缴费"),
            Map.entry("debts", "欠费管理"),
            Map.entry("reports", "报表中心"),
            Map.entry("rules", "收费规则"),
            Map.entry("users", "系统用户"),
            Map.entry("logs", "操作日志"),
            Map.entry("login-logs", "登录日志")
    );

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final BizQueryMapper bizQueryMapper;
    private final SpotMapper spotMapper;
    private final ZoneMapper zoneMapper;
    private final VehicleMapper vehicleMapper;
    private final ParkingRecordMapper parkingRecordMapper;
    private final FeeRuleMapper feeRuleMapper;
    private final PaymentMapper paymentMapper;
    private final SysUserMapper userMapper;
    private final OpLogMapper opLogMapper;
    private final LoginLogMapper loginLogMapper;
    private final OpLogService opLogService;

    public AiToolService(BizQueryMapper bizQueryMapper,
                         SpotMapper spotMapper,
                         ZoneMapper zoneMapper,
                         VehicleMapper vehicleMapper,
                         ParkingRecordMapper parkingRecordMapper,
                         FeeRuleMapper feeRuleMapper,
                         PaymentMapper paymentMapper,
                         SysUserMapper userMapper,
                         OpLogMapper opLogMapper,
                         LoginLogMapper loginLogMapper,
                         OpLogService opLogService) {
        this.bizQueryMapper = bizQueryMapper;
        this.spotMapper = spotMapper;
        this.zoneMapper = zoneMapper;
        this.vehicleMapper = vehicleMapper;
        this.parkingRecordMapper = parkingRecordMapper;
        this.feeRuleMapper = feeRuleMapper;
        this.paymentMapper = paymentMapper;
        this.userMapper = userMapper;
        this.opLogMapper = opLogMapper;
        this.loginLogMapper = loginLogMapper;
        this.opLogService = opLogService;
    }

    public List<Map<String, Object>> toolDefs() {
        List<Map<String, Object>> defs = new ArrayList<>();
        defs.add(fn("get_dashboard", "获取停车场经营看板汇总：车位总数/空闲/占用/停用、今日入场与出场车次、今日收入、本月收入、车辆总数、月卡数量、30天内到期的月卡、在场超过24小时的车辆。回答\"今天经营情况如何\"这类问题优先用它。", Map.of()));
        defs.add(fn("query_spots", "查询车位列表，可按状态、分区、车位号或绑定车牌筛选，并返回符合条件的总数。", Map.of(
                "status", prop("string", "free=空闲，occupied=有车占用，disabled=停用"),
                "zone", prop("string", "分区名称，支持模糊匹配，如\"东区\""),
                "keyword", prop("string", "车位号或绑定车牌的关键词"),
                "limit", prop("integer", "返回条数上限，默认20，最大50")
        )));
        defs.add(fn("query_zones", "查询所有停车分区，以及每个分区的车位总数和空闲数。", Map.of()));
        defs.add(fn("query_vehicles", "查询车辆档案，可按车牌/车主/电话/房号关键词、车辆类型、是否月卡、是否黑名单筛选。", Map.of(
                "keyword", prop("string", "车牌号/车主姓名/电话/房号关键词"),
                "vtype", prop("string", "resident=住户车辆，temp=临时车辆"),
                "monthly_card", prop("boolean", "true=只看有月卡的车辆，false=只看无月卡的车辆"),
                "blacklist", prop("boolean", "true=只看黑名单车辆"),
                "limit", prop("integer", "返回条数上限，默认20，最大50")
        )));
        defs.add(fn("query_records", "查询车辆进出记录，可按在场状态、车牌号、入场日期范围筛选。", Map.of(
                "status", prop("string", "in=当前在场，out=已出场"),
                "plate_no", prop("string", "车牌号，支持模糊匹配"),
                "start", prop("string", "入场日期起，格式 YYYY-MM-DD"),
                "end", prop("string", "入场日期止，格式 YYYY-MM-DD"),
                "limit", prop("integer", "返回条数上限，默认20，最大50")
        )));
        defs.add(fn("query_debts", "查询欠费。不传车牌号时返回全部欠费车牌汇总；传车牌号时返回该车的欠费明细。", Map.of(
                "plate_no", prop("string", "车牌号，可选；传则查询该车欠费明细")
        )));
        defs.add(fn("query_income_report", "查询指定月份的收入报表，含每日出场车次与收入、整月合计。", Map.of(
                "month", prop("string", "月份，格式 YYYY-MM，不传默认当月")
        )));
        defs.add(fn("get_fee_rules", "查询当前收费规则：免费时长（分钟）、每小时单价、每日封顶、月卡价格。", Map.of()));
        defs.add(fn("query_payments", "查询最近的月卡缴费记录（车牌、车主、续费月数、金额、起止日期）。", Map.of(
                "limit", prop("integer", "返回条数上限，默认10，最大50")
        )));
        defs.add(fn("query_logs", "查询最近的系统操作日志。", Map.of(
                "limit", prop("integer", "返回条数上限，默认15，最大50")
        )));
        defs.add(fn("query_login_logs", "查询最近的登录日志（仅管理员）：登录成功、失败、退出。", Map.of(
                "username", prop("string", "账号，支持模糊匹配"),
                "status", prop("string", "success=成功，fail=失败"),
                "action", prop("string", "login=登录，logout=退出，fail=失败"),
                "limit", prop("integer", "返回条数上限，默认15，最大50")
        )));
        defs.add(fn("query_users", "查询系统用户列表（仅管理员可用）。", Map.of(
                "limit", prop("integer", "返回条数上限，默认20，最大50")
        )));
        defs.add(requiredFn("add_vehicle", "登记一辆新车辆档案。写操作，会直接写入数据库。车牌号和车主姓名必填。", Map.of(
                "plate_no", prop("string", "车牌号，如 京A12345"),
                "owner_name", prop("string", "车主姓名"),
                "phone", prop("string", "联系电话"),
                "house_no", prop("string", "房号"),
                "vtype", prop("string", "resident=住户车辆（默认），temp=临时车辆"),
                "monthly_card", prop("boolean", "是否同时办理月卡"),
                "card_expire", prop("string", "月卡到期日，格式 YYYY-MM-DD，办理月卡时填写")
        ), List.of("plate_no", "owner_name")));
        defs.add(requiredFn("vehicle_entry", "办理车辆入场：自动分配车位（固定车位优先），返回分配的车位号和历史欠费。写操作。", Map.of(
                "plate_no", prop("string", "车牌号")
        ), List.of("plate_no")));
        defs.add(requiredFn("vehicle_exit", "办理车辆出场：自动计费（月卡有效免费，免费时长/按小时计费/每日封顶），释放车位。写操作。", Map.of(
                "plate_no", prop("string", "车牌号"),
                "unpaid", prop("boolean", "是否挂账未缴放行，默认 false（正常收费）"),
                "actual_fee", prop("number", "实收金额，不传默认按应收金额收取")
        ), List.of("plate_no")));
        defs.add(requiredFn("renew_monthly_card", "为车辆办理月卡续费，未到期会从到期日次日顺延，并生成缴费记录。写操作。", Map.of(
                "plate_no", prop("string", "车牌号"),
                "months", prop("integer", "续费月数，1~24")
        ), List.of("plate_no", "months")));
        defs.add(requiredFn("settle_debt", "结清某车牌的全部未缴欠费。写操作。", Map.of(
                "plate_no", prop("string", "车牌号")
        ), List.of("plate_no")));
        defs.add(requiredFn("add_spot", "新增一个车位，需要指定车位号和所属分区。写操作。", Map.of(
                "spot_no", prop("string", "车位号，如 A-001"),
                "zone", prop("string", "分区名称（如\"东区\"）或分区ID；不确定时先调用 query_zones"),
                "stype", prop("string", "fixed=固定车位，temporary=临时车位（默认）")
        ), List.of("spot_no", "zone")));
        defs.add(requiredFn("add_zone", "新增一个停车分区。写操作。", Map.of(
                "name", prop("string", "分区名称"),
                "remark", prop("string", "备注")
        ), List.of("name")));
        defs.add(fn("update_fee_rules", "修改收费规则，只需传要修改的字段（免费时长、每小时单价、每日封顶、月卡价格、规则名称）。写操作。", Map.of(
                "name", prop("string", "规则名称"),
                "free_minutes", prop("integer", "免费时长（分钟）"),
                "price_per_hour", prop("number", "每小时单价（元）"),
                "daily_cap", prop("number", "每日封顶（元）"),
                "monthly_price", prop("number", "月卡价格（元/月）")
        )));
        defs.add(requiredFn("navigate_page", "打开系统的功能页面。用户说\"打开/去/看看 xx 页面\"时调用。", Map.of(
                "page", prop("string", "页面标识：dashboard=数据看板，spots=车位管理，vehicles=车辆管理，records=进出管理，payments=月卡缴费，debts=欠费管理，reports=报表中心，rules=收费规则，users=系统用户（仅管理员），logs=操作日志，login-logs=登录日志（仅管理员）"),
                "vehicle_id", prop("integer", "可选，跳转月卡缴费页时预选车辆ID")
        ), List.of("page")));
        defs.add(fn("export_income_report", "导出指定月份的收入报表 Excel 文件并触发浏览器下载。用户说\"导出收入报表\"\"下载收入报表\"时调用。", Map.of(
                "month", prop("string", "月份，格式 YYYY-MM，不传默认当月")
        )));
        defs.add(fn("export_records", "导出指定日期范围的车辆进出记录 Excel 文件并触发浏览器下载。用户说\"导出进出记录\"\"下载进出记录\"时调用。", Map.of(
                "start", prop("string", "开始日期，格式 YYYY-MM-DD，不传默认当月1日"),
                "end", prop("string", "结束日期，格式 YYYY-MM-DD，不传默认当月最后一天")
        )));
        defs.add(fn("export_logs", "导出系统操作日志 Excel 文件并触发浏览器下载。用户说\"导出操作日志\"\"下载日志\"时调用。", Map.of()));
        defs.add(fn("export_login_logs", "导出登录日志 Excel 文件并触发浏览器下载。仅管理员可用。", Map.of(
                "username", prop("string", "账号，支持模糊匹配"),
                "status", prop("string", "success=成功，fail=失败"),
                "action", prop("string", "login=登录，logout=退出，fail=失败")
        )));
        return defs;
    }

    public Map<String, Object> exec(String name, Map<String, Object> rawArgs, CurrentUser user) {
        Map<String, Object> args = rawArgs == null ? Map.of() : rawArgs;
        return switch (name == null ? "" : name) {
            case "get_dashboard" -> getDashboard();
            case "query_spots" -> querySpots(args);
            case "query_zones" -> queryZones();
            case "query_vehicles" -> queryVehicles(args);
            case "query_records" -> queryRecords(args);
            case "query_debts" -> queryDebts(args);
            case "query_income_report" -> queryIncomeReport(args);
            case "get_fee_rules" -> getFeeRules();
            case "query_payments" -> queryPayments(args);
            case "query_logs" -> queryLogs(args);
            case "query_login_logs" -> queryLoginLogs(args, user);
            case "query_users" -> queryUsers(args, user);
            case "add_vehicle" -> addVehicle(args, user);
            case "vehicle_entry" -> vehicleEntry(args, user);
            case "vehicle_exit" -> vehicleExit(args, user);
            case "renew_monthly_card" -> renewMonthlyCard(args, user);
            case "settle_debt" -> settleDebt(args, user);
            case "add_spot" -> addSpot(args, user);
            case "add_zone" -> addZone(args, user);
            case "update_fee_rules" -> updateFeeRules(args, user);
            case "navigate_page" -> navigatePage(args, user);
            case "export_income_report" -> exportIncomeReport(args);
            case "export_records" -> exportRecords(args);
            case "export_logs" -> exportLogs();
            case "export_login_logs" -> exportLoginLogs(args, user);
            default -> fail("不支持的工具：" + name);
        };
    }

    private Map<String, Object> getDashboard() {
        Map<String, Object> spots = MapNormalize.one(bizQueryMapper.spotStat());
        int total = JsonMaps.toInt(spots.get("total"));
        int occupied = JsonMaps.toInt(spots.get("occupied"));
        QueryWrapper<ParkingRecord> inQw = new QueryWrapper<>();
        inQw.apply("DATE(entry_time)=CURDATE()");
        QueryWrapper<ParkingRecord> outQw = new QueryWrapper<>();
        outQw.apply("DATE(exit_time)=CURDATE()");
        long todayIn = parkingRecordMapper.selectCount(inQw);
        long todayOut = parkingRecordMapper.selectCount(outQw);
        double todayIncome = sumFee("DATE(exit_time)=CURDATE()");
        double monthIncome = sumFee("DATE_FORMAT(exit_time,'%Y-%m')=DATE_FORMAT(NOW(),'%Y-%m')");
        long vehicles = vehicleMapper.selectCount(null);
        long monthly = vehicleMapper.selectCount(new LambdaQueryWrapper<Vehicle>().eq(Vehicle::getMonthlyCard, 1));
        List<Map<String, Object>> longStay = new ArrayList<>();
        for (Map<String, Object> row : MapNormalize.list(bizQueryMapper.longStay())) {
            longStay.add(JsonMaps.of(
                    "plate_no", row.get("plate_no"),
                    "spot_no", row.get("spot_no") == null ? "" : row.get("spot_no"),
                    "entry_time", dt(row.get("entry_time")),
                    "hours", row.get("h")));
        }
        return ok("已获取经营看板数据", JsonMaps.of(
                "spots", JsonMaps.of(
                        "total", total,
                        "free", JsonMaps.toInt(spots.get("free")),
                        "occupied", occupied,
                        "disabled", JsonMaps.toInt(spots.get("disabled")),
                        "usage_rate", total == 0 ? 0 : Math.round(occupied * 100.0 / total)
                ),
                "today", JsonMaps.of("entry_count", todayIn, "exit_count", todayOut, "income", money(todayIncome)),
                "month_income", money(monthIncome),
                "vehicles", vehicles,
                "monthly_cards", monthly,
                "expire_soon", MapNormalize.list(bizQueryMapper.expireSoon()),
                "long_stay", longStay
        ));
    }

    private Map<String, Object> querySpots(Map<String, Object> args) {
        String status = str(args.get("status"));
        String zone = str(args.get("zone"));
        String keyword = str(args.get("keyword"));
        String zoneId = null;
        if (zone != null && !zone.isBlank()) {
            Zone z = zoneMapper.findByName(zone);
            if (z == null) {
                LambdaQueryWrapper<Zone> qw = new LambdaQueryWrapper<>();
                qw.like(Zone::getName, zone).last("LIMIT 1");
                z = zoneMapper.selectOne(qw);
            }
            zoneId = z == null ? "-1" : String.valueOf(z.getId());
        }
        int limit = limitOf(args.get("limit"), 20, 50);
        long total = bizQueryMapper.countSpots(zoneId, blankToNull(status), blankToNull(keyword));
        List<Map<String, Object>> rows = MapNormalize.list(
                bizQueryMapper.listSpots(zoneId, blankToNull(status), blankToNull(keyword), limit, 0));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "spot_no", r.get("spot_no"),
                    "zone", r.get("zone_name"),
                    "type", spotTypeText(str(r.get("stype"))),
                    "status", spotStatusText(str(r.get("status"))),
                    "plate_no", r.get("plate_no") == null ? "" : r.get("plate_no"),
                    "owner_name", r.get("owner_name") == null ? "" : r.get("owner_name")
            ));
        }
        return ok("共 " + total + " 个车位，返回 " + list.size() + " 条", JsonMaps.of("total", total, "list", list));
    }

    private Map<String, Object> queryZones() {
        List<Map<String, Object>> rows = MapNormalize.list(zoneMapper.listWithSpotCount());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "id", r.get("id"),
                    "name", r.get("name"),
                    "remark", r.get("remark") == null ? "" : r.get("remark"),
                    "spot_count", JsonMaps.toInt(r.get("spot_count")),
                    "free_count", JsonMaps.toInt(r.get("free_count"))
            ));
        }
        return ok("共 " + list.size() + " 个分区", JsonMaps.of("list", list));
    }

    private Map<String, Object> queryVehicles(Map<String, Object> args) {
        LambdaQueryWrapper<Vehicle> qw = new LambdaQueryWrapper<>();
        String keyword = str(args.get("keyword"));
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(Vehicle::getPlateNo, keyword)
                    .or().like(Vehicle::getOwnerName, keyword)
                    .or().like(Vehicle::getPhone, keyword)
                    .or().like(Vehicle::getHouseNo, keyword));
        }
        String vtype = str(args.get("vtype"));
        if (vtype != null && !vtype.isBlank()) {
            qw.eq(Vehicle::getVtype, vtype);
        }
        if (args.get("monthly_card") != null) {
            qw.eq(Vehicle::getMonthlyCard, isTruthy(args.get("monthly_card")) ? 1 : 0);
        }
        if (args.get("blacklist") != null) {
            qw.eq(Vehicle::getBlacklist, isTruthy(args.get("blacklist")) ? 1 : 0);
        }
        long total = vehicleMapper.selectCount(qw);
        qw.orderByDesc(Vehicle::getId).last("LIMIT " + limitOf(args.get("limit"), 20, 50));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Vehicle v : vehicleMapper.selectList(qw)) {
            list.add(JsonMaps.of(
                    "id", v.getId(),
                    "plate_no", v.getPlateNo(),
                    "owner_name", v.getOwnerName(),
                    "phone", v.getPhone() == null ? "" : v.getPhone(),
                    "house_no", v.getHouseNo() == null ? "" : v.getHouseNo(),
                    "vtype", vtypeText(v.getVtype()),
                    "monthly_card", Objects.equals(v.getMonthlyCard(), 1) ? "有" : "无",
                    "card_expire", v.getCardExpire() == null ? "" : DATE.format(v.getCardExpire()),
                    "blacklist", Objects.equals(v.getBlacklist(), 1) ? "是" : "否",
                    "blacklist_reason", v.getBlacklistReason() == null ? "" : v.getBlacklistReason()
            ));
        }
        return ok("共 " + total + " 辆车，返回 " + list.size() + " 条", JsonMaps.of("total", total, "list", list));
    }

    private Map<String, Object> queryRecords(Map<String, Object> args) {
        String status = blankToNull(str(args.get("status")));
        String plate = blankToNull(str(args.get("plate_no")));
        String start = blankToNull(str(args.get("start")));
        String end = blankToNull(str(args.get("end")));
        if (end != null) {
            end = end + " 23:59:59";
        }
        int limit = limitOf(args.get("limit"), 20, 50);
        long total = bizQueryMapper.countRecords(status, plate, start, end);
        List<Map<String, Object>> rows = MapNormalize.list(bizQueryMapper.listRecords(status, plate, start, end, limit, 0));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Double hoursIn = null;
            if ("in".equals(String.valueOf(r.get("status"))) && r.get("entry_time") != null) {
                try {
                    LocalDateTime entry = LocalDateTime.parse(String.valueOf(r.get("entry_time")).replace("T", " ").substring(0, 19),
                            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                    hoursIn = Math.round((System.currentTimeMillis() - entry.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) / 360000.0) / 10.0;
                } catch (Exception ignored) {
                    hoursIn = null;
                }
            }
            list.add(JsonMaps.of(
                    "id", r.get("id"),
                    "plate_no", r.get("plate_no"),
                    "spot_no", r.get("spot_no") == null ? "" : r.get("spot_no"),
                    "entry_time", dt(r.get("entry_time")),
                    "exit_time", r.get("exit_time") == null ? "" : dt(r.get("exit_time")),
                    "fee", money(r.get("fee")),
                    "actual_fee", r.get("actual_fee") == null ? null : money(r.get("actual_fee")),
                    "status", recordStatusText(str(r.get("status"))),
                    "pay_status", payStatusText(str(r.get("pay_status"))),
                    "hours_in", hoursIn
            ));
        }
        return ok("共 " + total + " 条记录，返回 " + list.size() + " 条", JsonMaps.of("total", total, "list", list));
    }

    private Map<String, Object> queryDebts(Map<String, Object> args) {
        String plate = str(args.get("plate_no"));
        if (plate != null && !plate.isBlank()) {
            List<Map<String, Object>> rows = MapNormalize.list(bizQueryMapper.debtDetail(plate.trim()));
            double total = 0;
            List<Map<String, Object>> list = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                double fee = money(r.get("fee"));
                if (fee <= 0) {
                    continue;
                }
                total += fee;
                list.add(JsonMaps.of(
                        "spot_no", r.get("spot_no") == null ? "" : r.get("spot_no"),
                        "entry_time", dt(r.get("entry_time")),
                        "exit_time", dt(r.get("exit_time")),
                        "fee", fee
                ));
            }
            total = money(total);
            return ok(plate + " 共 " + list.size() + " 笔欠费，合计 " + String.format("%.2f", total) + " 元",
                    JsonMaps.of("plate_no", plate, "count", list.size(), "total", total, "list", list));
        }
        List<Map<String, Object>> rows = MapNormalize.list(bizQueryMapper.debtSummary());
        double sum = 0;
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            double total = money(r.get("total"));
            sum += total;
            list.add(JsonMaps.of(
                    "plate_no", r.get("plate_no"),
                    "count", JsonMaps.toInt(r.get("cnt")),
                    "total", total,
                    "last_exit", dt(r.get("last_time"))
            ));
        }
        sum = money(sum);
        return ok("共有 " + list.size() + " 个车牌欠费，合计 " + String.format("%.2f", sum) + " 元",
                JsonMaps.of("count", list.size(), "total", sum, "list", list));
    }

    private Map<String, Object> queryIncomeReport(Map<String, Object> args) {
        String month = str(args.get("month"));
        if (month == null || !month.matches("\\d{4}-\\d{2}")) {
            month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        }
        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map<String, Object> r : MapNormalize.list(bizQueryMapper.incomeDaily(month))) {
            String d = r.get("d") == null ? "" : String.valueOf(r.get("d"));
            daily.add(JsonMaps.of(
                    "date", d.length() > 10 ? d.substring(0, 10) : d,
                    "count", JsonMaps.toLong(r.get("cnt")),
                    "income", money(r.get("income"))
            ));
        }
        Map<String, Object> sum = MapNormalize.one(bizQueryMapper.incomeSum(month));
        double income = money(sum.get("income"));
        return ok(month + " 收入合计 " + String.format("%.2f", income) + " 元", JsonMaps.of(
                "month", month,
                "total", JsonMaps.of("count", JsonMaps.toLong(sum.get("cnt")), "income", income),
                "daily", daily
        ));
    }

    private Map<String, Object> getFeeRules() {
        List<FeeRule> rows = feeRuleMapper.selectList(new QueryWrapper<FeeRule>().orderByAsc("id"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (FeeRule r : rows) {
            list.add(JsonMaps.of(
                    "id", r.getId(),
                    "name", r.getName(),
                    "free_minutes", r.getFreeMinutes(),
                    "price_per_hour", money(r.getPricePerHour()),
                    "daily_cap", money(r.getDailyCap()),
                    "monthly_price", money(r.getMonthlyPrice())
            ));
        }
        return ok("共 " + list.size() + " 条收费规则", JsonMaps.of("list", list));
    }

    private Map<String, Object> queryPayments(Map<String, Object> args) {
        int limit = limitOf(args.get("limit"), 10, 50);
        List<Map<String, Object>> rows = MapNormalize.list(bizQueryMapper.listPayments(limit, 0));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "plate_no", r.get("plate_no"),
                    "owner_name", r.get("owner_name"),
                    "months", JsonMaps.toInt(r.get("months")),
                    "amount", money(r.get("amount")),
                    "start_date", r.get("start_date"),
                    "end_date", r.get("end_date"),
                    "pay_time", dt(r.get("pay_time")),
                    "operator", r.get("operator") == null ? "" : r.get("operator")
            ));
        }
        return ok("最近 " + list.size() + " 笔月卡缴费记录", JsonMaps.of("list", list));
    }

    private Map<String, Object> queryLogs(Map<String, Object> args) {
        int limit = limitOf(args.get("limit"), 15, 50);
        QueryWrapper<com.zhibo.parking.entity.OpLog> qw = new QueryWrapper<>();
        qw.orderByDesc("id").last("LIMIT " + limit);
        List<Map<String, Object>> rows = MapNormalize.list(opLogMapper.selectMaps(qw));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "username", r.get("username"),
                    "action", r.get("action"),
                    "detail", r.get("detail") == null ? "" : r.get("detail"),
                    "time", dt(r.get("created_at"))
            ));
        }
        return ok("最近 " + list.size() + " 条操作日志", JsonMaps.of("list", list));
    }

    private Map<String, Object> queryLoginLogs(Map<String, Object> args, CurrentUser user) {
        if (user == null || !user.isAdmin()) {
            return fail("仅管理员可以查询登录日志");
        }
        QueryWrapper<com.zhibo.parking.entity.LoginLog> qw = new QueryWrapper<>();
        String username = blankToNull(str(args.get("username")));
        if (username != null) {
            qw.like("username", username);
        }
        String status = blankToNull(str(args.get("status")));
        if (status != null) {
            qw.eq("status", status);
        }
        String action = blankToNull(str(args.get("action")));
        if (action != null) {
            qw.eq("action", action);
        }
        qw.orderByDesc("id").last("LIMIT " + limitOf(args.get("limit"), 15, 50));
        List<Map<String, Object>> rows = MapNormalize.list(loginLogMapper.selectMaps(qw));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "username", r.get("username"),
                    "action", loginActionText(str(r.get("action"))),
                    "status", "success".equals(String.valueOf(r.get("status"))) ? "成功" : "失败",
                    "ip", r.get("ip") == null ? "" : r.get("ip"),
                    "detail", r.get("detail") == null ? "" : r.get("detail"),
                    "time", dt(r.get("created_at"))
            ));
        }
        return ok("最近 " + list.size() + " 条登录日志", JsonMaps.of("list", list));
    }

    private Map<String, Object> queryUsers(Map<String, Object> args, CurrentUser user) {
        if (user == null || !user.isAdmin()) {
            return fail("仅管理员可以查询系统用户");
        }
        int limit = limitOf(args.get("limit"), 20, 50);
        QueryWrapper<SysUser> qw = new QueryWrapper<>();
        qw.select("id", "username", "name", "role", "created_at").orderByAsc("id").last("LIMIT " + limit);
        List<Map<String, Object>> rows = MapNormalize.list(userMapper.selectMaps(qw));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            list.add(JsonMaps.of(
                    "id", r.get("id"),
                    "username", r.get("username"),
                    "name", r.get("name"),
                    "role", "admin".equals(String.valueOf(r.get("role"))) ? "管理员" : "操作员",
                    "created_at", dt(r.get("created_at"))
            ));
        }
        return ok("共 " + list.size() + " 个系统用户", JsonMaps.of("list", list));
    }

    @Transactional
    public Map<String, Object> addVehicle(Map<String, Object> args, CurrentUser user) {
        String plate = trim(args.get("plate_no"));
        String owner = trim(args.get("owner_name"));
        if (plate.isEmpty() || owner.isEmpty()) {
            return fail("车牌号和车主姓名必填");
        }
        boolean monthly = isTruthy(args.get("monthly_card"));
        Vehicle row = new Vehicle();
        row.setPlateNo(plate);
        row.setOwnerName(owner);
        row.setPhone(trim(args.get("phone")));
        row.setHouseNo(trim(args.get("house_no")));
        row.setVtype("temp".equals(str(args.get("vtype"))) ? "temp" : "resident");
        row.setMonthlyCard(monthly ? 1 : 0);
        row.setCardExpire(monthly ? parseDate(args.get("card_expire")) : null);
        try {
            vehicleMapper.insert(row);
        } catch (DuplicateKeyException error) {
            return fail("车牌 " + plate + " 已存在，请勿重复登记");
        }
        opLogService.log(user.username(), "AI 登记车辆", plate);
        return ok("已登记车辆 " + plate + "（车主 " + owner + "）", JsonMaps.of(
                "id", row.getId(),
                "plate_no", plate,
                "owner_name", owner,
                "monthly_card", monthly,
                "card_expire", monthly && row.getCardExpire() != null ? DATE.format(row.getCardExpire()) : ""
        ));
    }

    @Transactional
    public Map<String, Object> vehicleEntry(Map<String, Object> args, CurrentUser user) {
        String plate = trim(args.get("plate_no"));
        if (plate.isEmpty()) {
            return fail("请输入车牌号");
        }
        Vehicle veh = vehicleMapper.findByPlateNo(plate);
        if (veh == null) {
            Map<String, Object> result = fail("车辆 " + plate + " 尚未登记，请先登记车辆档案");
            result.put("data", JsonMaps.of("needRegister", true));
            return result;
        }
        if (Objects.equals(veh.getBlacklist(), 1)) {
            opLogService.log(user.username(), "AI 黑名单拦截", plate + " 拒绝入场");
            String reason = veh.getBlacklistReason() == null || veh.getBlacklistReason().isBlank() ? "未填写" : veh.getBlacklistReason();
            return fail("车辆 " + plate + " 已被列入黑名单，禁止入场（原因：" + reason + "）");
        }
        if (parkingRecordMapper.findInByPlate(plate) != null) {
            return fail("车辆 " + plate + " 已在场内，请勿重复入场");
        }
        double debt = queryDebt(plate);
        Spot spot = spotMapper.findFreeFixedByPlate(plate);
        if (spot == null) {
            String pref = "temp".equals(veh.getVtype()) ? "temporary" : "fixed";
            spot = spotMapper.findRandomFreeByType(pref);
        }
        if (spot == null) {
            spot = spotMapper.findRandomFree();
        }
        if (spot == null) {
            return fail("当前无空闲车位，无法入场");
        }
        LambdaUpdateWrapper<Spot> occupy = new LambdaUpdateWrapper<>();
        occupy.eq(Spot::getId, spot.getId()).set(Spot::getStatus, "occupied");
        spotMapper.update(null, occupy);
        ParkingRecord rec = new ParkingRecord();
        rec.setPlateNo(plate);
        rec.setSpotId(spot.getId());
        rec.setStatus("in");
        rec.setOperator(user.name());
        parkingRecordMapper.insert(rec);
        opLogService.log(user.username(), "AI 车辆入场", plate + " -> " + spot.getSpotNo());
        return ok("车辆 " + plate + " 已入场，分配车位 " + spot.getSpotNo(), JsonMaps.of(
                "record_id", rec.getId(),
                "spot_no", spot.getSpotNo(),
                "unpaid_debt", money(debt)
        ));
    }

    @Transactional
    public Map<String, Object> vehicleExit(Map<String, Object> args, CurrentUser user) {
        String plate = trim(args.get("plate_no"));
        if (plate.isEmpty()) {
            return fail("请输入车牌号");
        }
        ParkingRecord rec = parkingRecordMapper.findInByPlate(plate);
        if (rec == null) {
            return fail("车辆 " + plate + " 当前不在场内");
        }
        Vehicle veh = vehicleMapper.findByPlateNo(plate);
        FeeRule rule = feeRuleMapper.findDefault();
        if (rule == null) {
            return fail("收费规则不存在，无法计费");
        }
        FeeCalc calc = computeParkingFee(rec, veh, rule, System.currentTimeMillis());
        double fee = money(calc.fee);
        boolean unpaid = isTruthy(args.get("unpaid"));
        double actual = unpaid ? 0 : (args.get("actual_fee") != null ? JsonMaps.toDouble(args.get("actual_fee")) : fee);
        if (actual < 0) {
            return fail("实收金额无效");
        }
        String payStat = (unpaid && fee > 0) ? "unpaid" : (actual > 0 ? "paid" : "free");
        LambdaUpdateWrapper<ParkingRecord> update = new LambdaUpdateWrapper<>();
        update.eq(ParkingRecord::getId, rec.getId())
                .set(ParkingRecord::getStatus, "out")
                .setSql("exit_time = NOW()")
                .set(ParkingRecord::getFee, BigDecimal.valueOf(fee).setScale(2, RoundingMode.HALF_UP))
                .set(ParkingRecord::getActualFee, BigDecimal.valueOf(actual).setScale(2, RoundingMode.HALF_UP))
                .set(ParkingRecord::getPayStatus, payStat);
        parkingRecordMapper.update(null, update);
        if (rec.getSpotId() != null) {
            LambdaUpdateWrapper<Spot> freeSpot = new LambdaUpdateWrapper<>();
            freeSpot.eq(Spot::getId, rec.getSpotId()).eq(Spot::getStatus, "occupied").set(Spot::getStatus, "free");
            spotMapper.update(null, freeSpot);
        }
        opLogService.log(user.username(), "AI 车辆出场", plate + " 收费 " + actual + " 元");
        int minutes = (int) Math.round(calc.hours * 60);
        String tail = unpaid && fee > 0 ? "已挂账记欠费" : ("实收 " + String.format("%.2f", actual) + " 元");
        return ok("车辆 " + plate + " 已出场，停车约 " + (minutes / 60) + " 小时 " + (minutes % 60) + " 分，应收 "
                + String.format("%.2f", fee) + " 元，" + tail, JsonMaps.of(
                "fee", fee,
                "actual", actual,
                "free_by_monthly_card", calc.free,
                "hours", Math.round(calc.hours * 10) / 10.0,
                "pay_status", payStatusText(payStat),
                "card_covered_until", calc.cardCoveredUntil == null ? "" : calc.cardCoveredUntil
        ));
    }

    @Transactional
    public Map<String, Object> renewMonthlyCard(Map<String, Object> args, CurrentUser user) {
        String plate = trim(args.get("plate_no"));
        int months = JsonMaps.toInt(args.get("months"));
        if (plate.isEmpty()) {
            return fail("请输入车牌号");
        }
        if (months < 1 || months > 24) {
            return fail("续费月数需为 1~24 的整数");
        }
        Vehicle veh = vehicleMapper.findByPlateNo(plate);
        if (veh == null) {
            return fail("车辆 " + plate + " 未登记，请先登记车辆档案");
        }
        FeeRule rule = feeRuleMapper.findDefault();
        double monthly = (rule != null && rule.getMonthlyPrice() != null) ? rule.getMonthlyPrice().doubleValue() : 300;
        double amount = money(monthly * months);
        LocalDate today = LocalDate.now();
        LocalDate expire = veh.getCardExpire();
        LocalDate start = (expire != null && !expire.isBefore(today)) ? expire.plusDays(1) : today;
        LocalDate end = start.plusMonths(months);
        Payment payment = new Payment();
        payment.setVehicleId(veh.getId());
        payment.setMonths(months);
        payment.setAmount(BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP));
        payment.setStartDate(start);
        payment.setEndDate(end);
        payment.setRemark("AI 助手办理");
        payment.setOperator(user.name());
        paymentMapper.insert(payment);
        veh.setMonthlyCard(1);
        veh.setCardExpire(end);
        vehicleMapper.updateById(veh);
        opLogService.log(user.username(), "AI 月卡续费", plate + " " + months + "个月 ¥" + amount);
        return ok("已为 " + plate + " 续费 " + months + " 个月，金额 " + String.format("%.2f", amount)
                + " 元，月卡有效期至 " + DATE.format(end), JsonMaps.of(
                "amount", amount,
                "start_date", DATE.format(start),
                "end_date", DATE.format(end)
        ));
    }

    @Transactional
    public Map<String, Object> settleDebt(Map<String, Object> args, CurrentUser user) {
        String plate = trim(args.get("plate_no"));
        if (plate.isEmpty()) {
            return fail("请输入车牌号");
        }
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("COUNT(*) AS cnt", "IFNULL(SUM(fee),0) AS total")
                .eq("plate_no", plate)
                .eq("status", "out")
                .eq("pay_status", "unpaid")
                .gt("fee", 0);
        List<Map<String, Object>> rows = parkingRecordMapper.selectMaps(qw);
        Map<String, Object> sum = rows == null || rows.isEmpty() ? Map.of() : rows.get(0);
        long cnt = JsonMaps.toLong(sum.get("cnt"));
        double total = money(sum.get("total"));
        if (cnt == 0) {
            return fail("车辆 " + plate + " 没有未缴欠费");
        }
        LambdaUpdateWrapper<ParkingRecord> update = new LambdaUpdateWrapper<>();
        update.eq(ParkingRecord::getPlateNo, plate)
                .eq(ParkingRecord::getStatus, "out")
                .eq(ParkingRecord::getPayStatus, "unpaid")
                .gt(ParkingRecord::getFee, 0)
                .set(ParkingRecord::getPayStatus, "paid")
                .setSql("actual_fee = fee");
        parkingRecordMapper.update(null, update);
        opLogService.log(user.username(), "AI 结清欠费", plate + " " + cnt + "笔 ¥" + total);
        return ok("已结清 " + plate + " 的 " + cnt + " 笔欠费，合计 " + String.format("%.2f", total) + " 元",
                JsonMaps.of("count", cnt, "total", total));
    }

    @Transactional
    public Map<String, Object> addSpot(Map<String, Object> args, CurrentUser user) {
        String spotNo = trim(args.get("spot_no"));
        String zoneKey = trim(args.get("zone"));
        String stype = "fixed".equals(str(args.get("stype"))) ? "fixed" : "temporary";
        if (spotNo.isEmpty() || zoneKey.isEmpty()) {
            return fail("车位号和分区必填");
        }
        Zone zone;
        if (zoneKey.matches("\\d+")) {
            zone = zoneMapper.selectById(Long.parseLong(zoneKey));
        } else {
            zone = zoneMapper.findByName(zoneKey);
        }
        if (zone == null) {
            List<Map<String, Object>> all = new ArrayList<>();
            for (Zone z : zoneMapper.selectList(new QueryWrapper<Zone>().orderByAsc("id"))) {
                all.add(JsonMaps.of("id", z.getId(), "name", z.getName()));
            }
            Map<String, Object> result = fail("分区\"" + zoneKey + "\"不存在，请使用现有分区或先新增分区");
            result.put("data", JsonMaps.of("zones", all));
            return result;
        }
        Spot spot = new Spot();
        spot.setSpotNo(spotNo);
        spot.setZoneId(zone.getId());
        spot.setStype(stype);
        spot.setStatus("free");
        try {
            spotMapper.insert(spot);
        } catch (DuplicateKeyException error) {
            return fail("车位号 " + spotNo + " 已存在");
        }
        opLogService.log(user.username(), "AI 新增车位", spotNo + " @ " + zone.getName());
        return ok("已在分区「" + zone.getName() + "」新增" + spotTypeText(stype) + "车位 " + spotNo, JsonMaps.of(
                "spot_no", spotNo,
                "zone", zone.getName(),
                "type", spotTypeText(stype)
        ));
    }

    @Transactional
    public Map<String, Object> addZone(Map<String, Object> args, CurrentUser user) {
        String name = trim(args.get("name"));
        if (name.isEmpty()) {
            return fail("分区名称不能为空");
        }
        Zone zone = new Zone();
        zone.setName(name);
        zone.setRemark(trim(args.get("remark")));
        zoneMapper.insert(zone);
        opLogService.log(user.username(), "AI 新增分区", name);
        return ok("已新增分区「" + name + "」", JsonMaps.of("id", zone.getId(), "name", name));
    }

    @Transactional
    public Map<String, Object> updateFeeRules(Map<String, Object> args, CurrentUser user) {
        FeeRule cur = feeRuleMapper.findDefault();
        if (cur == null) {
            return fail("收费规则不存在");
        }
        String name = args.get("name") != null ? trim(args.get("name")) : cur.getName();
        int freeMinutes = args.get("free_minutes") != null ? JsonMaps.toInt(args.get("free_minutes"))
                : (cur.getFreeMinutes() == null ? 0 : cur.getFreeMinutes());
        double price = args.get("price_per_hour") != null ? JsonMaps.toDouble(args.get("price_per_hour"))
                : (cur.getPricePerHour() == null ? 0 : cur.getPricePerHour().doubleValue());
        double cap = args.get("daily_cap") != null ? JsonMaps.toDouble(args.get("daily_cap"))
                : (cur.getDailyCap() == null ? 0 : cur.getDailyCap().doubleValue());
        double monthly = args.get("monthly_price") != null ? JsonMaps.toDouble(args.get("monthly_price"))
                : (cur.getMonthlyPrice() == null ? 0 : cur.getMonthlyPrice().doubleValue());
        if (name.isEmpty()) {
            return fail("规则名称不能为空");
        }
        if (freeMinutes < 0) {
            return fail("免费时长必须大于等于 0");
        }
        if (!(price > 0)) {
            return fail("每小时单价必须大于 0");
        }
        if (!(cap > 0)) {
            return fail("每日封顶必须大于 0");
        }
        if (!(monthly > 0)) {
            return fail("月卡价格必须大于 0");
        }
        LambdaUpdateWrapper<FeeRule> update = new LambdaUpdateWrapper<>();
        update.eq(FeeRule::getId, cur.getId())
                .set(FeeRule::getName, name)
                .set(FeeRule::getFreeMinutes, freeMinutes)
                .set(FeeRule::getPricePerHour, BigDecimal.valueOf(price))
                .set(FeeRule::getDailyCap, BigDecimal.valueOf(cap))
                .set(FeeRule::getMonthlyPrice, BigDecimal.valueOf(monthly));
        feeRuleMapper.update(null, update);
        opLogService.log(user.username(), "AI 修改收费规则", "ID:" + cur.getId());
        Map<String, Object> next = JsonMaps.of(
                "name", name,
                "free_minutes", freeMinutes,
                "price_per_hour", money(price),
                "daily_cap", money(cap),
                "monthly_price", money(monthly)
        );
        return ok("收费规则已更新：免费 " + freeMinutes + " 分钟，" + String.format("%.2f", price)
                + " 元/小时，每日封顶 " + String.format("%.2f", cap) + " 元，月卡 "
                + String.format("%.2f", monthly) + " 元/月", next);
    }

    private Map<String, Object> navigatePage(Map<String, Object> args, CurrentUser user) {
        String page = str(args.get("page"));
        if (page == null || !PAGE_PATHS.containsKey(page)) {
            return fail("未知页面：" + page);
        }
        if (("users".equals(page) || "login-logs".equals(page)) && (user == null || !user.isAdmin())) {
            return fail("仅管理员可以打开该页面");
        }
        Map<String, Object> query = new LinkedHashMap<>();
        if ("payments".equals(page) && args.get("vehicle_id") != null) {
            query.put("vehicle_id", JsonMaps.toLong(args.get("vehicle_id")));
        }
        Map<String, Object> result = ok("已打开" + PAGE_NAMES.get(page) + "页面", JsonMaps.of("page", page, "title", PAGE_NAMES.get(page)));
        result.put("navigate", JsonMaps.of("path", PAGE_PATHS.get(page), "query", query));
        return result;
    }

    private Map<String, Object> exportIncomeReport(Map<String, Object> args) {
        String month = str(args.get("month"));
        if (month == null || !month.matches("\\d{4}-\\d{2}")) {
            month = monthRange().get("month");
        }
        Map<String, Object> result = ok("已生成 " + month + " 收入报表，正在下载", JsonMaps.of("month", month));
        result.put("download", JsonMaps.of("url", "/api/export/income?month=" + month, "filename", "收入报表_" + month + ".xlsx"));
        return result;
    }

    private Map<String, Object> exportRecords(Map<String, Object> args) {
        Map<String, String> range = monthRange();
        String start = (str(args.get("start")) != null && str(args.get("start")).matches("\\d{4}-\\d{2}-\\d{2}"))
                ? str(args.get("start")) : range.get("start");
        String end = (str(args.get("end")) != null && str(args.get("end")).matches("\\d{4}-\\d{2}-\\d{2}"))
                ? str(args.get("end")) : range.get("end");
        if (start.compareTo(end) > 0) {
            String tmp = start;
            start = end;
            end = tmp;
        }
        Map<String, Object> result = ok("已生成 " + start + " ~ " + end + " 进出记录，正在下载", JsonMaps.of("start", start, "end", end));
        result.put("download", JsonMaps.of(
                "url", "/api/export/records?start=" + start + "&end=" + end,
                "filename", "进出记录_" + start + "_" + end + ".xlsx"));
        return result;
    }

    private Map<String, Object> exportLogs() {
        String stamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        Map<String, Object> result = ok("已生成操作日志文件，正在下载", Map.of());
        result.put("download", JsonMaps.of("url", "/api/export/logs", "filename", "操作日志_" + stamp + ".xlsx"));
        return result;
    }

    private Map<String, Object> exportLoginLogs(Map<String, Object> args, CurrentUser user) {
        if (user == null || !user.isAdmin()) {
            return fail("仅管理员可以导出登录日志");
        }
        String stamp = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        StringBuilder url = new StringBuilder("/api/export/login-logs");
        List<String> qs = new ArrayList<>();
        String username = blankToNull(str(args.get("username")));
        if (username != null) {
            qs.add("username=" + username);
        }
        String status = blankToNull(str(args.get("status")));
        if (status != null) {
            qs.add("status=" + status);
        }
        String action = blankToNull(str(args.get("action")));
        if (action != null) {
            qs.add("action=" + action);
        }
        if (!qs.isEmpty()) {
            url.append("?").append(String.join("&", qs));
        }
        Map<String, Object> result = ok("已生成登录日志文件，正在下载", Map.of());
        result.put("download", JsonMaps.of("url", url.toString(), "filename", "登录日志_" + stamp + ".xlsx"));
        return result;
    }

    private double queryDebt(String plate) {
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("IFNULL(SUM(fee),0) AS debt")
                .eq("plate_no", plate)
                .eq("status", "out")
                .eq("pay_status", "unpaid");
        List<Map<String, Object>> rows = parkingRecordMapper.selectMaps(qw);
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        return JsonMaps.toDouble(rows.get(0).get("debt"));
    }

    private double sumFee(String applySql) {
        QueryWrapper<ParkingRecord> qw = new QueryWrapper<>();
        qw.select("IFNULL(SUM(actual_fee),0) AS s").eq("status", "out").apply(applySql);
        List<Map<String, Object>> rows = parkingRecordMapper.selectMaps(qw);
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        return JsonMaps.toDouble(rows.get(0).get("s"));
    }

    private FeeCalc computeParkingFee(ParkingRecord rec, Vehicle veh, FeeRule rule, long now) {
        long entry = rec.getEntryTime() == null ? now : rec.getEntryTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        double hours = (now - entry) / 3600000.0;
        double fee = calcFee(hours, rule);
        boolean free = false;
        String cardCoveredUntil = null;
        if (veh != null && Objects.equals(veh.getMonthlyCard(), 1) && veh.getCardExpire() != null) {
            long card = veh.getCardExpire().atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (card >= now) {
                fee = 0;
                free = true;
            } else if (card > entry) {
                fee = calcFee((now - card) / 3600000.0, rule);
                cardCoveredUntil = veh.getCardExpire() + " 23:59:59";
            }
        }
        return new FeeCalc(fee, free, hours, cardCoveredUntil);
    }

    private double calcFee(double hours, FeeRule rule) {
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

    private static Map<String, Object> fn(String name, String description, Map<String, Object> properties) {
        return requiredFn(name, description, properties, List.of());
    }

    private static Map<String, Object> requiredFn(String name, String description, Map<String, Object> properties, List<String> required) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        if (required != null && !required.isEmpty()) {
            parameters.put("required", required);
        }
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", parameters);
        return JsonMaps.of("type", "function", "function", function);
    }

    private static Map<String, Object> prop(String type, String description) {
        return JsonMaps.of("type", type, "description", description);
    }

    private static Map<String, Object> ok(String summary, Object data) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        result.put("summary", summary);
        result.put("data", data);
        return result;
    }

    private static Map<String, Object> fail(String msg) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", false);
        result.put("summary", msg);
        result.put("error", msg);
        return result;
    }

    private static int limitOf(Object value, int def, int max) {
        int n = JsonMaps.toInt(value);
        if (n <= 0) {
            return def;
        }
        return Math.min(n, max);
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String trim(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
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

    private static double money(Object value) {
        return Math.round(JsonMaps.toDouble(value) * 100.0) / 100.0;
    }

    private static String dt(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value).replace("T", " ");
        return text.length() >= 16 ? text.substring(0, 16) : text;
    }

    private static String spotStatusText(String status) {
        return switch (status == null ? "" : status) {
            case "free" -> "空闲";
            case "occupied" -> "占用";
            case "disabled" -> "停用";
            default -> status;
        };
    }

    private static String spotTypeText(String stype) {
        return "fixed".equals(stype) ? "固定" : ("temporary".equals(stype) ? "临时" : stype);
    }

    private static String recordStatusText(String status) {
        return "in".equals(status) ? "在场" : ("out".equals(status) ? "已出场" : status);
    }

    private static String payStatusText(String status) {
        return switch (status == null ? "" : status) {
            case "unpaid" -> "未缴";
            case "paid" -> "已缴";
            case "free" -> "免费";
            default -> status;
        };
    }

    private static String vtypeText(String vtype) {
        return "temp".equals(vtype) ? "临时" : "住户";
    }

    private static String loginActionText(String action) {
        return switch (action == null ? "" : action) {
            case "login" -> "登录";
            case "logout" -> "退出";
            case "fail" -> "失败";
            default -> action == null ? "" : action;
        };
    }

    private static LocalDate parseDate(Object value) {
        String text = trim(value);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text.substring(0, Math.min(10, text.length())));
        } catch (Exception error) {
            return null;
        }
    }

    private static Map<String, String> monthRange() {
        LocalDate now = LocalDate.now();
        String month = now.format(DateTimeFormatter.ofPattern("yyyy-MM"));
        LocalDate start = now.withDayOfMonth(1);
        LocalDate end = start.plusMonths(1).minusDays(1);
        return Map.of("month", month, "start", DATE.format(start), "end", DATE.format(end));
    }

    private record FeeCalc(double fee, boolean free, double hours, String cardCoveredUntil) {
    }
}
