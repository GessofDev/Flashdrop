package com.flashdrop.catalog.domain.model;

import java.time.LocalDateTime;

public record RestaurantPauseEvent(Long id, Long restaurantId, String action, String actor,
        LocalDateTime occurredAt, String reason, RestaurantPauseDuration duration, LocalDateTime pausedUntil,
        String idempotencyKey) { }
