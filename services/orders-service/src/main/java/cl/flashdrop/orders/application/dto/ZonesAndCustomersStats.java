package cl.flashdrop.orders.application.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Geographic demand (by commune and route distance) and customer retention breakdown.
 */
public record ZonesAndCustomersStats(
        UUID restaurantId,
        OffsetDateTime from,
        OffsetDateTime to,
        long totalOrders,
        BigDecimal avgDistanceKm,
        long newCustomers,
        long returningCustomers,
        List<CommuneStats> byCommune
) {

    public record CommuneStats(
            String commune,
            long orderCount,
            BigDecimal avgDistanceKm,
            Double avgEstimatedMinutes
    ) {}
}
