package com.orderly.api.dashboard.dto;

/**
 * One KPI of the dashboard header.
 *
 * @param value     current window value
 * @param previous  previous (equal length) window value
 * @param changePct relative change in percent, {@code null} when the previous
 *                  window is empty (no baseline to compare against)
 */
public record KpiValueResponse(
        double value,
        double previous,
        Double changePct
) {
}
