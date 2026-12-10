package com.orderly.api.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid Jwt jwt,
        @Valid Cors cors,
        @Valid Admin admin,
        @Valid Export export
) {
    public record Jwt(
            @NotBlank(message = "JWT_SECRET must be configured")
            @Size(min = 32, message = "JWT_SECRET must be at least 32 characters (256 bits)")
            String secret,
            @Positive long expirationMinutes
    ) {
    }

    public record Cors(@NotBlank String allowedOrigins) {
        public List<String> allowedOriginList() {
            return Arrays.stream(allowedOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
    }

    public record Admin(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record Export(@Positive int maxRows) {
    }
}
