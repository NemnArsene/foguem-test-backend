package com.orderly.api.dashboard.dto;

import java.time.Instant;
import java.util.UUID;

/** Row of the "Recent Orders" panel. */
public record RecentOrderResponse(
        UUID id,
        String orderNumber,
        String clientName,
        String clientInitials,
        double totalAmount,
        int status,
        String statusLabel,
        Instant createdAt
) {
}
