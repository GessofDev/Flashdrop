package com.flashdrop.reviews.infrastructure.adapter.inbound.rest.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Time-series rating summary for a review target over a bounded date range.
 */
public record TargetRatingTrendResponse(
        String targetType,
        Long targetId,
        OffsetDateTime from,
        OffsetDateTime to,
        String groupBy,
        String timezone,
        double average,
        long total,
        Map<String, Long> distribution,
        List<PeriodPoint> series
) {
    public record PeriodPoint(String period, long count, double average) {}
}
