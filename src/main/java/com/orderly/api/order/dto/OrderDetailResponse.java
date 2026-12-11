package com.orderly.api.order.dto;

import com.orderly.api.order.entity.CancellationReason;
import com.orderly.api.order.entity.Order;
import com.orderly.api.user.entity.Region;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderDetailResponse(
        UUID id,
        String orderNumber,
        OrderClientSummary client,
        Region region,
        Instant createdAt,
        BigDecimal totalAmount,
        int status,
        String statusLabel,
        List<OrderItemResponse> items,
        CancellationReason cancellationReason,
        String cancellationComment,
        Instant cancelledAt,
        String cancelledBy,
        Instant validatedAt,
        String validatedBy
) {
    public static OrderDetailResponse from(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems().stream()
                .map(OrderItemResponse::from)
                .toList();
        return new OrderDetailResponse(
                order.getId(),
                order.getOrderNumber(),
                OrderClientSummary.from(order.getClientId(), order.getClient()),
                order.getRegion(),
                order.getCreatedAt(),
                order.getTotalAmount(),
                order.getStatus().getCode(),
                order.getStatus().name(),
                itemResponses,
                order.getCancellationReason(),
                order.getCancellationComment(),
                order.getCancelledAt(),
                order.getCancelledBy(),
                order.getValidatedAt(),
                order.getValidatedBy()
        );
    }
}
