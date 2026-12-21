package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;

public record PauseRestaurantRequest(String reason, RestaurantPauseDuration duration) { }
