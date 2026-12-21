package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

public record SupportRestaurantDetail(@JsonUnwrapped SupportRestaurantSummary restaurant,
        List<OpeningHoursDto> hours, List<RestaurantPauseEventResponse> pauseHistory) { }
