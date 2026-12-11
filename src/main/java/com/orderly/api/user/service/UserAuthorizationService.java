package com.orderly.api.user.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.common.security.RolePermissions;
import com.orderly.api.user.dto.AuthorizationResponse;
import com.orderly.api.user.dto.UserAuthorizationItemResponse;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserAuthorizationService {

    private final JdbcTemplate jdbcTemplate;

    public static String toKey(String resource, String action) {
        return action.toLowerCase(Locale.ROOT) + "_" + resource.toLowerCase(Locale.ROOT);
    }

    public static String toLabel(String resource, String action) {
        String res = capitalize(resource);
        String act = capitalize(action);
        return res + " " + act + " " + res;
    }

    public static String toDescription(String resource, String action) {
        String key = toKey(resource, action);
        return "Authorization for " + resource.toLowerCase(Locale.ROOT) + " - " + key;
    }

    private static String capitalize(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    @Transactional(readOnly = true)
    public List<AuthorizationResponse> listCatalogAuthorizations() {
        List<AuthorizationResponse> rows = jdbcTemplate.query(
                """
                SELECT id, code, auth_key, label, description, resource, action, enabled, created_at, updated_at
                FROM authorizations
                ORDER BY resource ASC, action ASC
                """,
                (rs, rowNum) -> {
                    Timestamp createdTs = rs.getTimestamp("created_at");
                    Timestamp updatedTs = rs.getTimestamp("updated_at");
                    return new AuthorizationResponse(
                            rs.getObject("id", UUID.class),
                            rs.getString("code"),
                            rs.getString("auth_key"),
                            rs.getString("label"),
                            rs.getString("description"),
                            rs.getString("resource"),
                            rs.getString("action"),
                            rs.getBoolean("enabled"),
                            createdTs != null ? createdTs.toInstant() : Instant.now(),
                            updatedTs != null ? updatedTs.toInstant() : Instant.now()
                    );
                }
        );

        if (!rows.isEmpty()) {
            return rows;
        }

        Instant now = Instant.now();
        return new TreeSet<>(RolePermissions.allDefinedPermissions()).stream()
                .map(code -> {
                    String[] parts = code.split(":");
                    String resource = parts[0];
                    String action = parts[1];
                    return new AuthorizationResponse(
                            UUID.nameUUIDFromBytes(code.getBytes()),
                            code,
                            toKey(resource, action),
                            toLabel(resource, action),
                            toDescription(resource, action),
                            resource,
                            action,
                            true,
                            now,
                            now
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Set<GrantedAuthority> authoritiesFor(User user) {
        Set<String> effective = resolveEffectiveCodes(user.getId(), user.getRole());
        Set<GrantedAuthority> authorities = new HashSet<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
        for (String code : effective) {
            authorities.add(new SimpleGrantedAuthority(code));
        }
        return Set.copyOf(authorities);
    }

    @Transactional(readOnly = true)
    public List<String> resolveEffectiveCodeList(User user) {
        return new TreeSet<>(resolveEffectiveCodes(user.getId(), user.getRole())).stream().toList();
    }

    @Transactional(readOnly = true)
    public List<UserAuthorizationItemResponse> getUserAuthorizations(User user) {
        Set<String> roleDefaults = RolePermissions.permissionsFor(user.getRole());
        Set<String> effective = resolveEffectiveCodes(user.getId(), user.getRole());
        return listCatalogAuthorizations().stream()
                .map(auth -> new UserAuthorizationItemResponse(
                        auth.code(),
                        auth.key(),
                        auth.label(),
                        auth.description(),
                        auth.resource(),
                        auth.action(),
                        auth.enabled(),
                        effective.contains(auth.code()),
                        roleDefaults.contains(auth.code())
                ))
                .toList();
    }

    @Transactional
    public void updateUserAuthorizations(User user, Collection<String> desiredCodes) {
        Set<String> validCodes = RolePermissions.allDefinedPermissions();
        Set<String> targetCodes = new HashSet<>();
        if (desiredCodes != null) {
            for (String code : desiredCodes) {
                if (code == null || code.isBlank()) {
                    continue;
                }
                String normalized = code.trim().toUpperCase(Locale.ROOT);
                if (!validCodes.contains(normalized)) {
                    throw ApiException.badRequest(
                            ErrorCode.VALIDATION_ERROR,
                            "Unknown authorization code: " + code
                    );
                }
                targetCodes.add(normalized);
            }
        }

        ensureAuthorizationRowsExist(validCodes);

        jdbcTemplate.update("DELETE FROM user_authorizations WHERE user_id = ?", user.getId());

        Set<String> roleDefaults = RolePermissions.permissionsFor(user.getRole());
        for (String code : validCodes) {
            boolean shouldHave = targetCodes.contains(code);
            boolean hasByDefault = roleDefaults.contains(code);
            if (shouldHave != hasByDefault) {
                jdbcTemplate.update(
                        """
                        INSERT INTO user_authorizations (user_id, authorization_code, granted, updated_at)
                        VALUES (?, ?, ?, now())
                        """,
                        user.getId(),
                        code,
                        shouldHave
                );
            }
        }
    }

    private Set<String> resolveEffectiveCodes(UUID userId, UserRole role) {
        Set<String> effective = new HashSet<>(RolePermissions.permissionsFor(role));

        Map<String, Boolean> overrides = new HashMap<>();
        jdbcTemplate.query(
                "SELECT authorization_code, granted FROM user_authorizations WHERE user_id = ?",
                rs -> {
                    overrides.put(rs.getString("authorization_code"), rs.getBoolean("granted"));
                },
                userId
        );

        for (Map.Entry<String, Boolean> entry : overrides.entrySet()) {
            if (Boolean.TRUE.equals(entry.getValue())) {
                effective.add(entry.getKey());
            } else {
                effective.remove(entry.getKey());
            }
        }

        List<String> disabledCodes = jdbcTemplate.queryForList(
                "SELECT code FROM authorizations WHERE enabled = FALSE",
                String.class
        );
        disabledCodes.forEach(effective::remove);
        return effective;
    }

    private void ensureAuthorizationRowsExist(Set<String> codes) {
        for (String code : codes) {
            String[] parts = code.split(":");
            String resource = parts[0];
            String action = parts[1];
            jdbcTemplate.update(
                    """
                    INSERT INTO authorizations (id, code, auth_key, label, description, resource, action, enabled)
                    VALUES (?, ?, ?, ?, ?, ?, ?, TRUE)
                    ON CONFLICT (code) DO NOTHING
                    """,
                    UUID.randomUUID(),
                    code,
                    toKey(resource, action),
                    toLabel(resource, action),
                    toDescription(resource, action),
                    resource,
                    action
            );
        }
    }
}
