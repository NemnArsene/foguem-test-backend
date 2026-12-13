package com.orderly.api.dashboard.dto;

/** One day of the "Revenue Overview" chart. */
public record RevenuePointResponse(
        String date,
        double revenue,
        long orders
) {
}
