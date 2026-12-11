package com.orderly.api.user.dto;

public record UserAuthorizationItemResponse(
        String code,
        String key,
        String label,
        String description,
        String resource,
        String action,
        boolean enabled,
        boolean assigned,
        boolean roleDefault
) {
}
