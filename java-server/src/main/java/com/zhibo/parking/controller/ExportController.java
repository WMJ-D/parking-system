package com.zhibo.parking.controller;

import com.zhibo.parking.security.RequireAdmin;
import com.zhibo.parking.service.ExportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequestMapping("/api/export")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    @GetMapping("/records")
    public void records(HttpServletResponse response,
                        @RequestParam(required = false) String start,
                        @RequestParam(required = false) String end) throws IOException {
        exportService.exportRecords(response, start, end);
    }

    @GetMapping("/income")
    public void income(HttpServletResponse response,
                       @RequestParam(required = false) String month) throws IOException {
        exportService.exportIncome(response, month);
    }

    @GetMapping("/logs")
    public void logs(HttpServletResponse response,
                     @RequestParam(required = false) Integer limit) throws IOException {
        exportService.exportLogs(response, limit);
    }

    @GetMapping("/login-logs")
    @RequireAdmin
    public void loginLogs(HttpServletResponse response,
                          @RequestParam(required = false) String username,
                          @RequestParam(required = false) String status,
                          @RequestParam(required = false) String action,
                          @RequestParam(required = false) String start,
                          @RequestParam(required = false) String end,
                          @RequestParam(required = false) Integer limit) throws IOException {
        exportService.exportLoginLogs(response, username, status, action, start, end, limit);
    }
}
