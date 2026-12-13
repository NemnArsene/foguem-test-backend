package com.orderly.api.dashboard.dto;

/** Operational counters behind the topbar notification bell. */
public record AlertsResponse(
        long pendingOrders,
        long lowStockProducts,
        long outOfStockProducts
) {
}
