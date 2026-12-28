package cl.flashdrop.orders.application.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * Aggregated support ticket metrics for tickets linked to a restaurant's orders.
 * General tickets without {@code order_id} cannot be attributed to a restaurant without schema changes.
 */
public record SupportTicketsStats(
        UUID restaurantId,
        OffsetDateTime from,
        OffsetDateTime to,
        String scope,
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byCategory,
        Map<String, Long> byPriority,
        Double avgResolutionSeconds
) {
    public static final String SCOPE_ORDER_LINKED_ONLY = "ORDER_LINKED_ONLY";
}
