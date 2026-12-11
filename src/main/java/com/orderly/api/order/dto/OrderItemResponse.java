package com.orderly.api.order.dto;

import com.orderly.api.order.entity.OrderItem;
import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponse(
        UUID id,
        UUID productId,
        String productName,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal
) {
    public static OrderItemResponse from(OrderItem item) {
        UUID resolvedProductId = item.getProductId() != null
                ? item.getProductId()
                : (item.getProduct() != null ? item.getProduct().getId() : null);
        return new OrderItemResponse(
                item.getId(),
                resolvedProductId,
                item.getProductName(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal()
        );
    }
}
