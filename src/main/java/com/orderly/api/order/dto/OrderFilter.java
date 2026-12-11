package com.orderly.api.order.dto;

import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.user.entity.Region;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderFilter(
        UUID clientId,
        OrderStatus status,
        Region region,
        Instant dateFrom,
        Instant dateTo,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String search
) {
}
