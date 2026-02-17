package com.dboptimizer.controller;

import com.dboptimizer.dto.ApiDtos.*;
import com.dboptimizer.ml.BottleneckDetector;
import com.dboptimizer.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Dashboard and monitoring endpoints.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@Tag(name = "Dashboard", description = "Performance monitoring dashboard")
@CrossOrigin(origins = "*")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/stats")
    @Operation(summary = "Get dashboard statistics")
    public ResponseEntity<DashboardStats> getStats() {
        return ResponseEntity.ok(dashboardService.getDashboardStats());
    }

    @GetMapping("/health")
    @Operation(summary = "System health check")
    public ResponseEntity<HealthStatus> healthCheck() {
        return ResponseEntity.ok(HealthStatus.builder()
            .status("UP")
            .mlModelStatus("READY")
            .databaseConnection("CONNECTED")
            .build());
    }

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class HealthStatus {
        private String status;
        private String mlModelStatus;
        private String databaseConnection;
    }
}
