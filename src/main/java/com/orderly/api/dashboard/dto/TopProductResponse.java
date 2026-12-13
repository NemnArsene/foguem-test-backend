package com.orderly.api.dashboard.dto;

import java.util.UUID;

/** Best seller row of the "Top Selling Products" panel. */
public record TopProductResponse(
        UUID productId,
        String name,
        String imageUrl,
        long quantity,
        double revenue,
        Double growthPct
) {
}
