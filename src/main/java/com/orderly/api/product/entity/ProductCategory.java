package com.orderly.api.product.entity;

import java.util.Locale;

/**
 * Catalog grouping used by the admin dashboard ("Sales by Category") and the
 * product form. Stored as a STRING column so values stay readable in SQL.
 */
public enum ProductCategory {
    ELECTRONICS("Electronics"),
    FASHION("Fashion"),
    HOME_LIVING("Home & Living"),
    BEAUTY("Beauty"),
    SPORTS("Sports"),
    OTHER("Others");

    private final String label;

    ProductCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /**
     * Parses a raw value (enum name, label or free text). Returns {@code null}
     * when the value is not blank and not a known category, so callers can
     * reject it instead of silently falling back to {@link #OTHER}.
     */
    public static ProductCategory parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        for (ProductCategory category : values()) {
            if (category.name().equals(normalized) || category.getLabel().equalsIgnoreCase(raw.trim())) {
                return category;
            }
        }
        return null;
    }

    /** Same as {@link #parseOrNull} but falls back to {@link #OTHER}. */
    public static ProductCategory from(String raw) {
        ProductCategory parsed = parseOrNull(raw);
        return parsed != null ? parsed : OTHER;
    }
}
