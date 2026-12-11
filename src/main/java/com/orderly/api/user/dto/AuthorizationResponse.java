package com.orderly.api.user.dto;

import java.time.Instant;
import java.util.UUID;

public record AuthorizationResponse(
        UUID id,
        String code,
        String key,
        String label,
        String description,
        String resource,
        String action,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
}
