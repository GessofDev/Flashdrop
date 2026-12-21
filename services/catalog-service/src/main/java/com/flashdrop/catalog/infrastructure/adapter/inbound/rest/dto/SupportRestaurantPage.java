package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.util.List;

public record SupportRestaurantPage(List<SupportRestaurantSummary> items, int page, int size,
        long totalElements, long totalPages) { }
