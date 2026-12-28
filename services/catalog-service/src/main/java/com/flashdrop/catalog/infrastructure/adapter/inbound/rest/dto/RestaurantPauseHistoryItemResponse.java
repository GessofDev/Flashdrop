package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;

import java.time.Instant;
import java.time.ZoneId;

/**
 * Restaurant-facing pause event DTO. Intentionally omits {@code actor} (support operator email),
 * which is restricted to internal audit endpoints.
 */
public record RestaurantPauseHistoryItemResponse(
        String action,
        Instant occurredAt,
        String duration,
        Instant pausedUntil,
        String reason
) {
    public static RestaurantPauseHistoryItemResponse fromDomain(RestaurantPauseEvent event, ZoneId zone) {
        return new RestaurantPauseHistoryItemResponse(
                event.action(),
                event.occurredAt() == null ? null : event.occurredAt().atZone(zone).toInstant(),
                event.duration() == null ? null : event.duration().name(),
                event.pausedUntil() == null ? null : event.pausedUntil().atZone(zone).toInstant(),
                event.reason());
    }
}
