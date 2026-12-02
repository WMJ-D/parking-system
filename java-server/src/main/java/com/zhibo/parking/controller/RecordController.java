package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.service.RecordService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/records")
public class RecordController {

    private final RecordService recordService;

    public RecordController(RecordService recordService) {
        this.recordService = recordService;
    }

    @GetMapping
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String start,
            @RequestParam(required = false) String end,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(recordService.list(status, keyword, start, end, page, size));
    }

    @PostMapping("/entry")
    public ApiResponse<Map<String, Object>> entry(@RequestBody(required = false) Map<String, Object> body) {
        Object plate = body == null ? null : body.get("plate_no");
        return ApiResponse.ok(recordService.entry(plate == null ? null : String.valueOf(plate)));
    }

    @GetMapping("/{id}/fee")
    public ApiResponse<Map<String, Object>> fee(@PathVariable Long id) {
        return ApiResponse.ok(recordService.fee(id));
    }

    @PostMapping("/{id}/exit")
    public ApiResponse<Map<String, Object>> exit(@PathVariable Long id,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        return ApiResponse.ok(recordService.exit(id, body));
    }

    @PostMapping("/{id}/pay")
    public ApiResponse<Void> pay(@PathVariable Long id,
                                 @RequestBody(required = false) Map<String, Object> body) {
        recordService.pay(id, body);
        return ApiResponse.ok();
    }
}
