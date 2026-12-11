package com.orderly.api.auth.dto;

import com.orderly.api.common.security.RolePermissions;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.service.UserAuthorizationService;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String email,
        String firstName,
        String lastName,
        String fullName,
        UserRole role,
        String phone,
        Region region,
        List<String> authorizations,
        List<String> authorizationKeys
) {
    public static UserProfileResponse from(User user) {
        List<String> defaultCodes = new TreeSet<>(RolePermissions.permissionsFor(user.getRole())).stream().toList();
        return from(user, defaultCodes);
    }

    public static UserProfileResponse from(User user, List<String> authorizations) {
        String phone = user instanceof Client client ? client.getPhone() : null;
        Region region = user instanceof Client client ? client.getRegion() : null;
        List<String> keys = authorizations.stream()
                .map(code -> {
                    String[] parts = code.split(":");
                    return UserAuthorizationService.toKey(parts[0], parts[1]);
                })
                .toList();
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getFullName(),
                user.getRole(),
                phone,
                region,
                authorizations,
                keys
        );
    }
}
