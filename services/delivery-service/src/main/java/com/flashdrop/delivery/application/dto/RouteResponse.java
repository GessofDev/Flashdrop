package com.flashdrop.delivery.application.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RouteResponse(
        Long id,
        Long orderId,
        String pickupAddress,
        String deliveryAddress,
        Double distanceKm,
        Integer estimatedMinutes,
        String status,
        Instant createdAt,
        String code,
        String receptionMode,
        boolean deliveryPinRequired,
        String commune,
        BigDecimal pickupLatitude,
        BigDecimal pickupLongitude,
        Long merchantId,
        String restaurantName,
        BigDecimal total,
        BigDecimal deliveryFee
) {

    /** Sin nombre del local ni total (rutas que no consultan orders-service). */
    public RouteResponse(Long id, Long orderId, String pickupAddress, String deliveryAddress,
                         Double distanceKm, Integer estimatedMinutes, String status,
                         Instant createdAt, String code, String receptionMode,
                         boolean deliveryPinRequired, String commune,
                         BigDecimal pickupLatitude, BigDecimal pickupLongitude, Long merchantId) {
        this(id, orderId, pickupAddress, deliveryAddress, distanceKm, estimatedMinutes, status,
                createdAt, code, receptionMode, deliveryPinRequired, commune,
                pickupLatitude, pickupLongitude, merchantId, null, null, null);
    }

    public RouteResponse(Long id, Long orderId, String pickupAddress, String deliveryAddress,
                         Double distanceKm, Integer estimatedMinutes, String status,
                         Instant createdAt, String code) {
        this(id, orderId, pickupAddress, deliveryAddress, distanceKm, estimatedMinutes, status,
                createdAt, code, "NORMAL", false, null, null, null, null);
    }

    public RouteResponse(Long id, Long orderId, String pickupAddress, String deliveryAddress,
                         Double distanceKm, Integer estimatedMinutes, String status,
                         Instant createdAt, String code, String receptionMode,
                         boolean deliveryPinRequired) {
        this(id, orderId, pickupAddress, deliveryAddress, distanceKm, estimatedMinutes, status,
                createdAt, code, receptionMode, deliveryPinRequired, null, null, null, null);
    }

    public RouteResponse(Long id, Long orderId, String pickupAddress, String deliveryAddress,
                         Double distanceKm, Integer estimatedMinutes, String status,
                         Instant createdAt, String code, String receptionMode,
                         boolean deliveryPinRequired, String commune) {
        this(id, orderId, pickupAddress, deliveryAddress, distanceKm, estimatedMinutes, status,
                createdAt, code, receptionMode, deliveryPinRequired, commune, null, null, null);
    }

    public RouteResponse(Long id, Long orderId, String pickupAddress, String deliveryAddress,
                         Double distanceKm, Integer estimatedMinutes, String status,
                         Instant createdAt, String code, String receptionMode,
                         boolean deliveryPinRequired, String commune,
                         BigDecimal pickupLatitude, BigDecimal pickupLongitude) {
        this(id, orderId, pickupAddress, deliveryAddress, distanceKm, estimatedMinutes, status,
                createdAt, code, receptionMode, deliveryPinRequired, commune,
                pickupLatitude, pickupLongitude, null);
    }
}
