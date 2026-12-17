package com.flashdrop.delivery.application.dto;

public record SupportDeliveryPersonItemResponse(
        Long id,
        String userId,
        String nombre,
        String estado,
        long entregas30d,
        long cancelaciones7d,
        Long orderId
) {
}
