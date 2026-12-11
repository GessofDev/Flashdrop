package com.flashdrop.catalog.domain.valueobjects;

import java.math.BigDecimal;

public record Coordinates(BigDecimal latitude, BigDecimal longitude) {

    public static final BigDecimal MIN_LATITUDE = new BigDecimal("-90");
    public static final BigDecimal MAX_LATITUDE = new BigDecimal("90");
    public static final BigDecimal MIN_LONGITUDE = new BigDecimal("-180");
    public static final BigDecimal MAX_LONGITUDE = new BigDecimal("180");

    public Coordinates {
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException("Both latitude and longitude are required");
        }
        if (latitude.compareTo(MIN_LATITUDE) < 0 || latitude.compareTo(MAX_LATITUDE) > 0) {
            throw new IllegalArgumentException("La latitud debe estar entre -90 y 90");
        }
        if (longitude.compareTo(MIN_LONGITUDE) < 0 || longitude.compareTo(MAX_LONGITUDE) > 0) {
            throw new IllegalArgumentException("La longitud debe estar entre -180 y 180");
        }
    }

    public static Coordinates ofNullable(BigDecimal latitude, BigDecimal longitude) {
        if (latitude == null && longitude == null) {
            return null;
        }
        return new Coordinates(latitude, longitude);
    }
}
