package com.orderly.api.auth.dto;

import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String email,
        String firstName,
        String lastName,
        String fullName,
        UserRole role,
        String phone,
        Region region
) {
    public static UserProfileResponse from(User user) {
        String phone = user instanceof Client client ? client.getPhone() : null;
        Region region = user instanceof Client client ? client.getRegion() : null;
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getFullName(),
                user.getRole(),
                phone,
                region
        );
    }
}
