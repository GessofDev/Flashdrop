package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.flashdrop.catalog.domain.model.Restaurant;

/** Vista administrativa: incluye el dueño, que el catálogo público no expone. */
public record AdminRestaurantResponse(
        Long id,
        String name,
        String address,
        Long ownerUserId,
        boolean acceptingOrders,
        boolean open,
        BigDecimal latitude,
        BigDecimal longitude
) {
    public static AdminRestaurantResponse fromDomain(Restaurant restaurant, Long ownerUserId, LocalDateTime now) {
        return new AdminRestaurantResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getAddress(),
                ownerUserId,
                restaurant.isAcceptingOrders(),
                restaurant.isOpenAt(now),
                restaurant.getLatitude(),
                restaurant.getLongitude());
    }
}
