package com.flashdrop.catalog.domain.exception;

import java.time.LocalDateTime;
import com.flashdrop.catalog.domain.model.Restaurant;

public class RestaurantPauseConflictException extends RuntimeException {
    private final Restaurant restaurant;
    private final LocalDateTime moment;

    public RestaurantPauseConflictException(String message, Restaurant restaurant, LocalDateTime moment) {
        super(message);
        this.restaurant = restaurant;
        this.moment = moment;
    }

    public Restaurant getRestaurant() { return restaurant; }
    public LocalDateTime getMoment() { return moment; }
}
