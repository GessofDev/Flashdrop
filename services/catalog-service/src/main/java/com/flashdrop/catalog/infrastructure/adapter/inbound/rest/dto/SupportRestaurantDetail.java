package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;

public record SupportRestaurantDetail(@JsonUnwrapped SupportRestaurantSummary restaurant,
        List<OpeningHoursDto> hours, List<RestaurantPauseEvent> pauseHistory) { }
