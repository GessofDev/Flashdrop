package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.time.LocalDateTime;
import com.flashdrop.catalog.domain.model.Restaurant;

public record SupportRestaurantSummary(Long id, String name, String address, String status,
        LocalDateTime pausedUntil, String pauseReason) {
    public static SupportRestaurantSummary fromDomain(Restaurant store, LocalDateTime now) {
        boolean paused = store.isPausedAt(now);
        return new SupportRestaurantSummary(store.getId(), store.getName(), store.getAddress(),
                paused ? "PAUSADO" : store.isOpenAt(now) ? "ABIERTO" : "CERRADO",
                paused ? store.getPausedUntil() : null, paused ? store.getPauseReason() : null);
    }
}
