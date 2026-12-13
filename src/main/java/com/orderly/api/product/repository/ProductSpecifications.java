package com.orderly.api.product.repository;

import com.orderly.api.product.entity.Product;
import com.orderly.api.product.entity.ProductCategory;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    public static Specification<Product> withFilters(String search, BigDecimal minPrice, BigDecimal maxPrice) {
        return withFilters(search, minPrice, maxPrice, null, null);
    }

    public static Specification<Product> withFilters(
            String search,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock
    ) {
        return withFilters(search, minPrice, maxPrice, inStock, null);
    }

    public static Specification<Product> withFilters(
            String search,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean inStock,
            String category
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("name")), pattern));
            }
            if (minPrice != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("price"), minPrice));
            }
            if (maxPrice != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("price"), maxPrice));
            }
            if (Boolean.TRUE.equals(inStock)) {
                predicates.add(cb.greaterThan(root.get("stock"), 0));
            }
            if (category != null && !category.isBlank()) {
                ProductCategory parsed = ProductCategory.parseOrNull(category);
                // Unknown value: return nothing instead of silently dropping the filter.
                predicates.add(parsed != null
                        ? cb.equal(root.get("category"), parsed)
                        : cb.disjunction());
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
