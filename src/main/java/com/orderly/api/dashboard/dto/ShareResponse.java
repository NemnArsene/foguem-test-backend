package com.orderly.api.dashboard.dto;

/** Share of a whole (category revenue, customers per region). */
public record ShareResponse(
        String key,
        String label,
        double value,
        double sharePct
) {
}
