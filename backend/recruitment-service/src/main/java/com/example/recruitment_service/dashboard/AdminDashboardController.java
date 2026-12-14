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

@RestController
@RequestMapping({"/api/v1/admin/dashboard", "/admin/dashboard"})
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService dashboardService;

    public AdminDashboardController(AdminDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public ResponseEntity<AdminDashboardSummaryResponse> getSummary() {
        return ResponseEntity.ok(dashboardService.getSummary());
    }

    @GetMapping("/trends")
    public ResponseEntity<AdminDashboardTrendsResponse> getTrends(
            @RequestParam(defaultValue = "week") String range) {
        return ResponseEntity.ok(dashboardService.getTrends(range));
    }

    @GetMapping("/alerts")
    public ResponseEntity<AdminDashboardAlertsResponse> getAlerts() {
        return ResponseEntity.ok(dashboardService.getAlerts());
    }
}
