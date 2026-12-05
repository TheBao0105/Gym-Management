package com.gymmanagement.controller;

import com.gymmanagement.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/health")
@Tag(name = "System", description = "Kiểm tra trạng thái hệ thống")
public class HealthController {

    @GetMapping
    @Operation(summary = "Kiểm tra trạng thái backend API")
    public ResponseEntity<ApiResponse<Map<String, Object>>> health() {
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
                "status", "UP",
                "service", "gym-management",
                "timestamp", Instant.now().toString()
        )));
    }
}
