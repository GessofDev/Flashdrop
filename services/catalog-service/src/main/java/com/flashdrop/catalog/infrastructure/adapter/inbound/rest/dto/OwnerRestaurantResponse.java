package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.time.OffsetDateTime;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

/** Support reasons are private to the owner, not part of the public catalog. */
public record OwnerRestaurantResponse(@JsonUnwrapped RestaurantResponse restaurant,
        OffsetDateTime pausedUntil, String pauseReason) { }
