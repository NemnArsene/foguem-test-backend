package com.orderly.api.common.security;

import com.orderly.api.user.entity.UserRole;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public final class RolePermissions {

    private static final Map<UserRole, Set<String>> PERMISSIONS = new EnumMap<>(UserRole.class);

    static {
        PERMISSIONS.put(UserRole.CLIENT, Set.of(
                permission(Resource.PRODUCT, Action.VIEW),
                permission(Resource.ORDER, Action.CREATE),
                permission(Resource.ORDER, Action.VIEW),
                permission(Resource.ORDER, Action.UPDATE),
                permission(Resource.USER, Action.VIEW)
        ));

        PERMISSIONS.put(UserRole.ADMIN, Set.of(
                permission(Resource.PRODUCT, Action.VIEW),
                permission(Resource.PRODUCT, Action.CREATE),
                permission(Resource.PRODUCT, Action.UPDATE),
                permission(Resource.PRODUCT, Action.DELETE),
                permission(Resource.PRODUCT, Action.EXPORT),
                permission(Resource.ORDER, Action.VIEW),
                permission(Resource.ORDER, Action.UPDATE),
                permission(Resource.ORDER, Action.EXPORT),
                permission(Resource.USER, Action.VIEW),
                permission(Resource.USER, Action.UPDATE),
                permission(Resource.USER, Action.DELETE),
                permission(Resource.USER, Action.EXPORT)
        ));
    }

    private RolePermissions() {
    }

    public static String permission(Resource resource, Action action) {
        return resource.name() + ":" + action.name();
    }

    public static Set<String> permissionsFor(UserRole role) {
        return PERMISSIONS.getOrDefault(role, Set.of());
    }

    public static Set<String> allDefinedPermissions() {
        Set<String> all = new HashSet<>();
        PERMISSIONS.values().forEach(all::addAll);
        return Set.copyOf(all);
    }

    public static Set<GrantedAuthority> authoritiesFor(UserRole role) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        for (String perm : PERMISSIONS.getOrDefault(role, Set.of())) {
            authorities.add(new SimpleGrantedAuthority(perm));
        }
        return Set.copyOf(authorities);
    }
}
