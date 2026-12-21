package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

public record RestaurantPauseConflictResponse(int status, String error, String message,
        SupportRestaurantSummary currentState) { }
