package com.orderly.api.dashboard.dto;

import java.util.List;

/**
 * Payload of {@code GET /api/v1/dashboard}: KPI header, chart series and the
 * panels of the admin sales dashboard.
 */
public record DashboardResponse(
        PeriodResponse period,
        KpiValueResponse revenue,
        KpiValueResponse orders,
        KpiValueResponse newCustomers,
        KpiValueResponse conversionRate,
        List<RevenuePointResponse> revenueSeries,
        List<ShareResponse> salesByCategory,
        List<TopProductResponse> topProducts,
        List<RecentOrderResponse> recentOrders,
        List<ShareResponse> customersByRegion,
        AlertsResponse alerts
) {
}
