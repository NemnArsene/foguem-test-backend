package com.orderly.api.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.net.URI;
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
        @Valid Export export,
        Cloudinary cloudinary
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

    public record Cloudinary(
            String url,
            String cloudName,
            String apiKey,
            String apiSecret,
            String folder
    ) {
        public ResolvedCloudinary resolve() {
            String resolvedCloud = blankToNull(cloudName);
            String resolvedKey = blankToNull(apiKey);
            String resolvedSecret = blankToNull(apiSecret);

            if ((resolvedCloud == null || resolvedKey == null || resolvedSecret == null)
                    && url != null && !url.isBlank()) {
                URI uri = URI.create(url.trim());
                if ("cloudinary".equalsIgnoreCase(uri.getScheme())) {
                    if (resolvedCloud == null) {
                        resolvedCloud = blankToNull(uri.getHost());
                    }
                    String userInfo = uri.getUserInfo();
                    if (userInfo != null && userInfo.contains(":")) {
                        String[] creds = userInfo.split(":", 2);
                        if (resolvedKey == null) {
                            resolvedKey = blankToNull(creds[0]);
                        }
                        if (resolvedSecret == null) {
                            resolvedSecret = blankToNull(creds[1]);
                        }
                    }
                }
            }

            String resolvedFolder = blankToNull(folder);
            if (resolvedFolder == null) {
                resolvedFolder = "orderly/products";
            }
            return new ResolvedCloudinary(resolvedCloud, resolvedKey, resolvedSecret, resolvedFolder);
        }

        private static String blankToNull(String value) {
            if (value == null) return null;
            String trimmed = value.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
    }

    public record ResolvedCloudinary(String cloudName, String apiKey, String apiSecret, String folder) {
        public boolean isConfigured() {
            return cloudName != null && apiKey != null && apiSecret != null;
        }
    }
}
