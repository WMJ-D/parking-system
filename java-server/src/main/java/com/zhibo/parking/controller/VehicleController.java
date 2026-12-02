package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.service.VehicleService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/vehicles")
public class VehicleController {

    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @GetMapping
    public ApiResponse<PageData<Map<String, Object>>> list(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "vtype", required = false) String vtype,
            @RequestParam(value = "monthly", required = false) String monthly,
            @RequestParam(value = "blacklist", required = false) String blacklist,
            @RequestParam(value = "page", required = false) String page,
            @RequestParam(value = "size", required = false) String size) {
        AuthContext.require();
        return ApiResponse.ok(vehicleService.list(keyword, vtype, monthly, blacklist, page, size));
    }

    @PostMapping
    public ApiResponse<Void> create(@RequestBody(required = false) Map<String, Object> body) {
        vehicleService.create(body, AuthContext.require().username());
        return ApiResponse.ok();
    }

    @PutMapping("/{id}/blacklist")
    public ApiResponse<Void> updateBlacklist(@PathVariable("id") long id,
                                             @RequestBody(required = false) Map<String, Object> body) {
        vehicleService.updateBlacklist(id, body, AuthContext.require().username());
        return ApiResponse.ok();
    }

    @PutMapping("/{id}")
    public ApiResponse<Void> update(@PathVariable("id") long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        vehicleService.update(id, body, AuthContext.require().username());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable("id") long id) {
        vehicleService.delete(id, AuthContext.require().username());
        return ApiResponse.ok();
    }
}
