package com.orderly.api.order.repository;

import com.orderly.api.order.dto.OrderFilter;
import com.orderly.api.order.entity.Order;
import com.orderly.api.user.entity.Client;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class OrderSpecifications {

    private OrderSpecifications() {
    }

    public static Specification<Order> withFilter(OrderFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (filter.clientId() != null) {
                predicates.add(cb.equal(root.get("clientId"), filter.clientId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.region() != null) {
                predicates.add(cb.equal(root.get("region"), filter.region()));
            }
            if (filter.dateFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.dateFrom()));
            }
            if (filter.dateTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.dateTo()));
            }
            if (filter.minAmount() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("totalAmount"), filter.minAmount()));
            }
            if (filter.maxAmount() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("totalAmount"), filter.maxAmount()));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String pattern = "%" + filter.search().trim().toLowerCase(Locale.ROOT) + "%";
                Join<Order, Client> clientJoin = root.join("client", JoinType.LEFT);
                Predicate byOrderNumber = cb.like(cb.lower(root.get("orderNumber")), pattern);
                Predicate byFirstName = cb.like(cb.lower(clientJoin.get("firstName")), pattern);
                Predicate byLastName = cb.like(cb.lower(clientJoin.get("lastName")), pattern);
                Predicate byEmail = cb.like(cb.lower(clientJoin.get("email")), pattern);
                predicates.add(cb.or(byOrderNumber, byFirstName, byLastName, byEmail));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
