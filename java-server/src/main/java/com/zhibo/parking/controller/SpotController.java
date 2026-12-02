package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.service.SpotService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/spots")
public class SpotController {

    private final SpotService spotService;

    public SpotController(SpotService spotService) {
        this.spotService = spotService;
    }

    @GetMapping
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(value = "zone_id", required = false) String zoneId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) String page,
            @RequestParam(value = "size", required = false) String size) {
        AuthContext.require();
        return ApiResponse.ok(spotService.list(zoneId, status, keyword, page, size));
    }

    @GetMapping("/map")
    public ApiResponse<List<Map<String, Object>>> map() {
        AuthContext.require();
        return ApiResponse.ok(spotService.mapAll());
    }

    @PostMapping
    public ApiResponse<Void> create(@RequestBody(required = false) Map<String, Object> body) {
        spotService.create(body, AuthContext.require().username());
        return ApiResponse.ok();
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable("id") long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        spotService.update(id, body, AuthContext.require().username());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") long id) {
        spotService.delete(id, AuthContext.require().username());
        return ApiResponse.ok();
    }
}
