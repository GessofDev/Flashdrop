package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import com.flashdrop.catalog.domain.model.Restaurant;

public record SupportRestaurantSummary(Long id, String name, String address, String status,
        OffsetDateTime pausedUntil, String pauseReason) {
    public static SupportRestaurantSummary fromDomain(Restaurant store, ZonedDateTime moment) {
        LocalDateTime now = moment.toLocalDateTime();
        boolean paused = store.isPausedAt(now);
        return new SupportRestaurantSummary(store.getId(), store.getName(), store.getAddress(),
                paused ? "PAUSADO" : store.isOpenAt(now) ? "ABIERTO" : "CERRADO",
                paused && store.getPausedUntil() != null
                        ? store.getPausedUntil().atZone(moment.getZone()).toOffsetDateTime() : null, paused ? store.getPauseReason() : null);
    }
}
