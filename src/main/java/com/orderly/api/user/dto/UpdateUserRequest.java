package com.orderly.api.user.dto;

import com.orderly.api.user.entity.Region;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record UpdateUserRequest(
        @NotBlank(message = "First name is required")
        @Size(min = 2, max = 100)
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(min = 2, max = 100)
        String lastName,

        @Size(max = 40)
        String phone,

        Region region,

        @NotNull(message = "Enabled status is required")
        Boolean enabled,

        List<String> authorizationCodes
) {
}
