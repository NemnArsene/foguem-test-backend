package com.orderly.api.user.dto;

import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserDetailResponse(
        UUID id,
        String email,
        String firstName,
        String lastName,
        String fullName,
        UserRole role,
        String phone,
        Region region,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt,
        List<UserAuthorizationItemResponse> authorizations
) {
    public static UserDetailResponse from(User user, List<UserAuthorizationItemResponse> authorizations) {
        String phone = user instanceof Client client ? client.getPhone() : null;
        Region region = user instanceof Client client ? client.getRegion() : null;
        return new UserDetailResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getFullName(),
                user.getRole(),
                phone,
                region,
                user.isEnabled(),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                authorizations
        );
    }
}
