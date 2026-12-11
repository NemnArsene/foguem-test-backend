package com.orderly.api.export;

import java.util.List;

public record TabularExport(
        String title,
        List<String> headers,
        List<List<String>> rows
) {
    public static String safeCell(String value) {
        return value == null ? "" : value;
    }

    public static String sanitizeFormula(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }
}
