package com.orderly.api.dashboard.dto;

import java.time.LocalDate;

/**
 * Window covered by the dashboard plus the equal-length window it is compared
 * against ("from last month" deltas).
 */
public record PeriodResponse(
        LocalDate from,
        LocalDate to,
        LocalDate previousFrom,
        LocalDate previousTo,
        int days,
        String label
) {
}
