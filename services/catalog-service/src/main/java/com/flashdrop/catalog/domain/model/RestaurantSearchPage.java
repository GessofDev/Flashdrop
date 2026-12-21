package com.flashdrop.catalog.domain.model;

import java.util.List;

public record RestaurantSearchPage(List<Restaurant> items, long totalElements) { }
