package com.orderly.api.dashboard.controller;

import com.orderly.api.dashboard.dto.DashboardResponse;
import com.orderly.api.dashboard.service.DashboardService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin sales dashboard: KPI header, chart series and operational panels.
 * Both bounds are inclusive {@code yyyy-MM-dd} dates, defaulting to the last
 * 30 days (UTC).
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    @PreAuthorize("""
            hasRole('ADMIN')
                    and hasAuthority('ORDER:VIEW')
                    and hasAuthority('USER:VIEW')
                    and hasAuthority('PRODUCT:VIEW')
            """)
    public DashboardResponse getDashboard(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return dashboardService.getDashboard(from, to);
    }
}
