package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;

public record RestaurantPauseEventResponse(Long id, Long restaurantId, String action, String actor,
        OffsetDateTime occurredAt, String reason, RestaurantPauseDuration duration, OffsetDateTime pausedUntil,
        String idempotencyKey) {
    public static RestaurantPauseEventResponse fromDomain(RestaurantPauseEvent event, ZoneId zone) {
        return new RestaurantPauseEventResponse(event.id(), event.restaurantId(), event.action(), event.actor(),
                withZone(event.occurredAt(), zone), event.reason(), event.duration(),
                withZone(event.pausedUntil(), zone), event.idempotencyKey());
    }

    private static OffsetDateTime withZone(LocalDateTime value, ZoneId zone) {
        return value == null ? null : value.atZone(zone).toOffsetDateTime();
    }
}
