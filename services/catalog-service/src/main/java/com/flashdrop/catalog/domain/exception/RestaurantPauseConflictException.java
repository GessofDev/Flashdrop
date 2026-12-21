package com.flashdrop.catalog.domain.exception;

import java.time.ZonedDateTime;
import com.flashdrop.catalog.domain.model.Restaurant;

public class RestaurantPauseConflictException extends RuntimeException {
    /** Null when the requested store does not exist. */
    private final Restaurant restaurant;
    private final ZonedDateTime moment;

    public RestaurantPauseConflictException(String message, Restaurant restaurant, ZonedDateTime moment) {
        super(message);
        this.restaurant = restaurant;
        this.moment = moment;
    }

    public Restaurant getRestaurant() { return restaurant; }
    public ZonedDateTime getMoment() { return moment; }
}
