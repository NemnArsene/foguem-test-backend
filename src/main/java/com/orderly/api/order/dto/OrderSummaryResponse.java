package com.orderly.api.order.dto;

import com.orderly.api.order.entity.Order;
import com.orderly.api.user.entity.Region;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderSummaryResponse(
        UUID id,
        String orderNumber,
        OrderClientSummary client,
        Region region,
        Instant createdAt,
        BigDecimal totalAmount,
        int status,
        String statusLabel
) {
    public static OrderSummaryResponse from(Order order) {
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNumber(),
                OrderClientSummary.from(order.getClientId(), order.getClient()),
                order.getRegion(),
                order.getCreatedAt(),
                order.getTotalAmount(),
                order.getStatus().getCode(),
                order.getStatus().name()
        );
    }
}
