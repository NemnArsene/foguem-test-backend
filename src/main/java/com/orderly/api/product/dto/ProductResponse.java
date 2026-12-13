package com.orderly.api.product.dto;

import com.orderly.api.product.entity.Product;
import com.orderly.api.product.entity.ProductCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        String name,
        String description,
        BigDecimal price,
        Integer stock,
        String category,
        String imageUrl,
        String imagePublicId,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStock(),
                product.getCategory() == null ? ProductCategory.OTHER.name() : product.getCategory().name(),
                product.getImageUrl(),
                product.getImagePublicId(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
