package com.orderly.api.order.dto;

import com.orderly.api.order.entity.OrderItem;
import com.orderly.api.product.entity.ProductCategory;
import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponse(
        UUID id,
        UUID productId,
        String productName,
        String productImageUrl,
        String productCategory,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal lineTotal
) {
    public static OrderItemResponse from(OrderItem item) {
        UUID resolvedProductId = item.getProductId() != null
                ? item.getProductId()
                : (item.getProduct() != null ? item.getProduct().getId() : null);
        String resolvedImageUrl = item.getProductImageUrl() != null
                ? item.getProductImageUrl()
                : (item.getProduct() != null ? item.getProduct().getImageUrl() : null);
        ProductCategory resolvedCategory = item.getProductCategory() != null
                ? item.getProductCategory()
                : (item.getProduct() != null && item.getProduct().getCategory() != null
                        ? item.getProduct().getCategory()
                        : ProductCategory.OTHER);
        return new OrderItemResponse(
                item.getId(),
                resolvedProductId,
                item.getProductName(),
                resolvedImageUrl,
                resolvedCategory.name(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal()
        );
    }
}
