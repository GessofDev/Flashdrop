package cl.flashdrop.orders.application.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Operational timing, SLA expiration, and status transition metrics for a restaurant.
 * Note: stage durations, actor-role counts, and courier pickup wait rely on
 * {@code order_status_history}, which is only populated for orders created after migration V19.
 * {@code historyCoverageFrom} reports the earliest recorded transition among the orders in the
 * queried range (not the global V19 migration date).
 */
public record OperationsStats(
        UUID restaurantId,
        OffsetDateTime from,
        OffsetDateTime to,
        long totalOrders,
        Double avgAcceptanceSeconds,
        long storeResponseExpiredCount,
        double storeResponseExpiredRate,
        Double avgCourierWaitSeconds,
        long courierTimeoutCount,
        long ordersWithoutHistoryCount,
        OffsetDateTime historyCoverageFrom,
        List<StageDuration> stageDurations,
        Map<String, Long> transitionsByActorRole
) {

    public record StageDuration(String fromStatus, String toStatus, double avgSeconds, long sampleCount) {}
}
