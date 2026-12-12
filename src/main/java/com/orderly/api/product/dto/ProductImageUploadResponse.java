package com.orderly.api.product.dto;

public record ProductImageUploadResponse(
        String imageUrl,
        String imagePublicId
) {
}
