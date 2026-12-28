package cl.flashdrop.orders.application.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Aggregated order, status, and refund metrics for a single restaurant over a bounded period.
 */
public record StatsOverview(
        UUID restaurantId,
        OffsetDateTime from,
        OffsetDateTime to,
        String groupBy,
        String timezone,
        long totalOrders,
        BigDecimal totalRevenue,
        List<PeriodPoint> byPeriod,
        Map<String, Long> byStatus,
        RefundStats refunds
) {

    public record PeriodPoint(String period, long orderCount, BigDecimal revenue) {}

    public record RefundStats(
            BigDecimal totalAmount,
            Map<String, Long> countByStatus,
            Map<String, Long> countByType,
            Map<String, Long> countByReason
    ) {}
}
