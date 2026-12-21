package com.flashdrop.catalog.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record RestaurantPauseEvent(Long id, Long restaurantId, String action, String actor,
        LocalDateTime occurredAt, String reason, RestaurantPauseDuration duration, LocalDateTime pausedUntil,
        UUID idempotencyKey) { }
