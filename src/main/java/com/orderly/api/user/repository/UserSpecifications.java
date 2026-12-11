package com.orderly.api.user.repository;

import com.orderly.api.user.entity.Admin;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class UserSpecifications {

    private UserSpecifications() {
    }

    public static Specification<User> withFilters(String search, UserRole role) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (role == UserRole.ADMIN) {
                predicates.add(cb.equal(root.type(), Admin.class));
            } else if (role == UserRole.CLIENT) {
                predicates.add(cb.equal(root.type(), Client.class));
            }

            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                Predicate byEmail = cb.like(cb.lower(root.get("email")), pattern);
                Predicate byFirstName = cb.like(cb.lower(root.get("firstName")), pattern);
                Predicate byLastName = cb.like(cb.lower(root.get("lastName")), pattern);
                predicates.add(cb.or(byEmail, byFirstName, byLastName));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
