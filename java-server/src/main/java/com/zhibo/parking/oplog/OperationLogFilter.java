package com.zhibo.parking.oplog;

import com.zhibo.parking.common.ClientInfo;
import com.zhibo.parking.common.SensitiveMasker;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import com.zhibo.parking.service.OpLogService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
@Order(Ordered.LOWEST_PRECEDENCE - 50)
public class OperationLogFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> SKIP_PREFIX = Set.of("/api/auth/", "/api/ai/chat");
    private static final Map<String, String> MODULES = Map.ofEntries(
            Map.entry("/api/spots", "车位管理"),
            Map.entry("/api/zones", "分区管理"),
            Map.entry("/api/vehicles", "车辆管理"),
            Map.entry("/api/records", "进出管理"),
            Map.entry("/api/payments", "月卡缴费"),
            Map.entry("/api/debts", "欠费管理"),
            Map.entry("/api/rules", "收费规则"),
            Map.entry("/api/users", "系统用户"),
            Map.entry("/api/logs", "操作日志"),
            Map.entry("/api/login-logs", "登录日志"),
            Map.entry("/api/export", "数据导出"),
            Map.entry("/api/ai", "AI 助手")
    );

    private final OpLogService opLogService;

    public OperationLogFilter(OpLogService opLogService) {
        this.opLogService = opLogService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if (!WRITE_METHODS.contains(method) || path == null || !path.startsWith("/api/")) {
            return true;
        }
        return SKIP_PREFIX.stream().anyMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long started = System.currentTimeMillis();
        String contentType = request.getContentType();
        boolean jsonBody = contentType != null && contentType.contains(MediaType.APPLICATION_JSON_VALUE);
        HttpServletRequest wrappedRequest = jsonBody ? new ContentCachingRequestWrapper(request) : request;
        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(wrappedRequest, wrappedResponse);
        } finally {
            try {
                writeLog(wrappedRequest, wrappedResponse, System.currentTimeMillis() - started);
            } catch (Exception ignored) {
                // 审计失败不影响主流程
            }
            wrappedResponse.copyBodyToResponse();
        }
    }

    private void writeLog(HttpServletRequest request, ContentCachingResponseWrapper response, long duration) {
        CurrentUser user = AuthContext.get();
        if (user == null) {
            return;
        }
        String method = request.getMethod();
        String path = request.getRequestURI();
        String query = request.getQueryString() == null ? "" : request.getQueryString();
        String requestBody = "";
        if (request instanceof ContentCachingRequestWrapper wrapper) {
            byte[] bytes = wrapper.getContentAsByteArray();
            if (bytes.length > 0) {
                requestBody = SensitiveMasker.maskJson(new String(bytes, StandardCharsets.UTF_8));
            }
        }
        String responseBody = "";
        String respType = response.getContentType();
        if (respType != null && respType.contains("json")) {
            byte[] bytes = response.getContentAsByteArray();
            if (bytes.length > 0) {
                responseBody = SensitiveMasker.maskJson(new String(bytes, StandardCharsets.UTF_8));
            }
        }
        int httpCode = response.getStatus();
        String status = httpCode < 400 ? "success" : "fail";
        String action = inferAction(method, path);
        String detail = buildDetail(method, path, httpCode, duration);
        opLogService.logAudit(user.username(), action, detail, method, path, query,
                requestBody, httpCode, responseBody, ClientInfo.ip(request), ClientInfo.userAgent(request),
                (int) duration, status);
    }

    private static String inferAction(String method, String path) {
        String module = "系统";
        for (Map.Entry<String, String> entry : MODULES.entrySet()) {
            if (path.startsWith(entry.getKey())) {
                module = entry.getValue();
                break;
            }
        }
        String verb = switch (method) {
            case "POST" -> path.contains("/export") ? "导出" : "新增";
            case "PUT", "PATCH" -> "修改";
            case "DELETE" -> "删除";
            default -> method;
        };
        if (path.contains("/entry")) {
            return "车辆入场";
        }
        if (path.contains("/exit")) {
            return "车辆出场";
        }
        if (path.contains("/blacklist")) {
            return "车辆黑名单";
        }
        if (path.contains("/settle")) {
            return "结清欠费";
        }
        if (path.contains("/password")) {
            return "修改密码";
        }
        return verb + module;
    }

    private static String buildDetail(String method, String path, int code, long duration) {
        return method + " " + path + " → " + code + " (" + duration + "ms)";
    }
}
