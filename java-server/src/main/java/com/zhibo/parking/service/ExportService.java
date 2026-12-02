package com.zhibo.parking.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.entity.LoginLog;
import com.zhibo.parking.entity.OpLog;
import com.zhibo.parking.mapper.BizQueryMapper;
import com.zhibo.parking.mapper.LoginLogMapper;
import com.zhibo.parking.mapper.OpLogMapper;
import com.zhibo.parking.security.AuthContext;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class ExportService {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final BizQueryMapper bizQueryMapper;
    private final OpLogMapper opLogMapper;
    private final LoginLogMapper loginLogMapper;
    private final OpLogService opLogService;
    private final LoginLogService loginLogService;

    public ExportService(BizQueryMapper bizQueryMapper,
                         OpLogMapper opLogMapper,
                         LoginLogMapper loginLogMapper,
                         OpLogService opLogService,
                         LoginLogService loginLogService) {
        this.bizQueryMapper = bizQueryMapper;
        this.opLogMapper = opLogMapper;
        this.loginLogMapper = loginLogMapper;
        this.opLogService = opLogService;
        this.loginLogService = loginLogService;
    }

    public void exportRecords(HttpServletResponse response, String start, String end) throws IOException {
        String from = (start == null || start.isBlank()) ? "2000-01-01" : start;
        String to = (end == null || end.isBlank()) ? "2099-12-31" : end;
        List<Map<String, Object>> rows = MapNormalize.list(
                bizQueryMapper.listRecords(null, null, from, to + " 23:59:59", Integer.MAX_VALUE, 0));
        opLogService.log(AuthContext.require().username(), "导出记录", from + "~" + to + " 共" + rows.size() + "条");
        List<List<String>> head = headers("车牌号", "车位", "入场时间", "出场时间", "应收(元)", "实收(元)", "状态", "缴费状态", "操作员");
        List<List<Object>> data = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String status = "in".equals(String.valueOf(r.get("status"))) ? "在场" : "已出场";
            String pay = switch (String.valueOf(r.get("pay_status"))) {
                case "paid" -> "已缴";
                case "free" -> "免费";
                case "unpaid" -> "未缴";
                default -> r.get("pay_status") == null ? "" : String.valueOf(r.get("pay_status"));
            };
            Object actual = r.get("actual_fee");
            data.add(List.of(
                    nz(r.get("plate_no")),
                    nz(r.get("spot_no")),
                    nz(r.get("entry_time")),
                    nz(r.get("exit_time")),
                    JsonMaps.toDouble(r.get("fee")),
                    actual == null ? "" : actual,
                    status,
                    pay,
                    nz(r.get("operator"))));
        }
        write(response, "进出记录_" + from + "_" + to + ".xlsx", "进出记录", head, data);
    }

    public void exportIncome(HttpServletResponse response, String month) throws IOException {
        String m = (month != null && month.matches("\\d{4}-\\d{2}"))
                ? month
                : LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        List<Map<String, Object>> rows = MapNormalize.list(bizQueryMapper.incomeDaily(m));
        opLogService.log(AuthContext.require().username(), "导出收入报表", m);
        List<List<String>> head = headers("日期", "出场车次", "收入(元)");
        List<List<Object>> data = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String d = r.get("d") == null ? "" : String.valueOf(r.get("d"));
            if (d.length() > 10) {
                d = d.substring(0, 10);
            }
            data.add(List.of(d, JsonMaps.toLong(r.get("cnt")), JsonMaps.toDouble(r.get("income"))));
        }
        write(response, "收入报表_" + m + ".xlsx", "收入报表", head, data);
    }

    public void exportLogs(HttpServletResponse response, Integer limitParam) throws IOException {
        int limit = limitParam == null ? 10000 : limitParam;
        limit = Math.min(Math.max(limit, 1), 50000);
        LambdaQueryWrapper<OpLog> qw = new LambdaQueryWrapper<>();
        qw.orderByDesc(OpLog::getId).last("LIMIT " + limit);
        List<OpLog> rows = opLogMapper.selectList(qw);
        opLogService.log(AuthContext.require().username(), "导出操作日志", "共" + rows.size() + "条");
        List<List<String>> head = headers("时间", "操作人", "操作", "详情");
        DateTimeFormatter ts = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        List<List<Object>> data = new ArrayList<>();
        for (OpLog row : rows) {
            data.add(List.of(
                    row.getCreatedAt() == null ? "" : ts.format(row.getCreatedAt()),
                    nz(row.getUsername()),
                    nz(row.getAction()),
                    row.getDetail() == null ? "" : row.getDetail()));
        }
        write(response, "操作日志_" + LocalDate.now().format(DAY) + ".xlsx", "操作日志", head, data);
    }

    public void exportLoginLogs(HttpServletResponse response, String username, String status, String action,
                                String start, String end, Integer limitParam) throws IOException {
        int limit = limitParam == null ? 10000 : limitParam;
        limit = Math.min(Math.max(limit, 1), 50000);
        var qw = loginLogService.buildQuery(username, status, action, start, end);
        qw.orderByDesc("id").last("LIMIT " + limit);
        List<LoginLog> rows = loginLogMapper.selectList(qw);
        opLogService.log(AuthContext.require().username(), "导出登录日志", "共" + rows.size() + "条");
        List<List<String>> head = headers("时间", "账号", "类型", "结果", "IP", "浏览器", "详情");
        DateTimeFormatter ts = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        List<List<Object>> data = new ArrayList<>();
        for (LoginLog row : rows) {
            data.add(List.of(
                    row.getCreatedAt() == null ? "" : ts.format(row.getCreatedAt()),
                    nz(row.getUsername()),
                    loginActionText(row.getAction()),
                    "success".equals(row.getStatus()) ? "成功" : "失败",
                    nz(row.getIp()),
                    nz(row.getUserAgent()),
                    row.getDetail() == null ? "" : row.getDetail()));
        }
        write(response, "登录日志_" + LocalDate.now().format(DAY) + ".xlsx", "登录日志", head, data);
    }

    private static String loginActionText(String action) {
        return switch (action == null ? "" : action) {
            case "login" -> "登录";
            case "logout" -> "退出";
            case "fail" -> "失败";
            default -> action == null ? "" : action;
        };
    }

    private void write(HttpServletResponse response, String filename, String sheet,
                       List<List<String>> head, List<List<Object>> data) throws IOException {
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(XLSX);
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + encoded + "\"; filename*=UTF-8''" + encoded);
        EasyExcel.write(response.getOutputStream())
                .autoCloseStream(false)
                .head(head)
                .sheet(sheet)
                .doWrite(data);
    }

    private static List<List<String>> headers(String... names) {
        List<List<String>> head = new ArrayList<>();
        for (String name : names) {
            head.add(List.of(name));
        }
        return head;
    }

    private static String nz(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
