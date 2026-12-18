package com.example.recruitment_service.dashboard;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardAlertsResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardSummaryResponse;
import com.example.recruitment_service.dashboard.AdminDashboardDtos.AdminDashboardTrendsResponse;
import com.example.recruitment_service.dto.ApiResponse;

@RestController
@RequestMapping({"/api/v1/admin/dashboard", "/admin/dashboard"})
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    public AdminDashboardController(AdminDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<AdminDashboardSummaryResponse>> getSummary() {
        return ResponseEntity.ok(ApiResponse.success("OK", dashboardService.getSummary()));
    }

    @GetMapping("/trends")
    public ResponseEntity<ApiResponse<AdminDashboardTrendsResponse>> getTrends(
            @RequestParam(defaultValue = "week") String range) {
        return ResponseEntity.ok(ApiResponse.success("OK", dashboardService.getTrends(range)));
    }

    @GetMapping("/alerts")
    public ResponseEntity<ApiResponse<AdminDashboardAlertsResponse>> getAlerts() {
        return ResponseEntity.ok(ApiResponse.success("OK", dashboardService.getAlerts()));
    }
}
