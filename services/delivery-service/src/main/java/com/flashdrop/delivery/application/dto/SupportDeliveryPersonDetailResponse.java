package com.flashdrop.delivery.application.dto;

public record SupportDeliveryPersonDetailResponse(
        Long id,
        String userId,
        String nombre,
        String estado,
        long entregas30d,
        long cancelaciones7d,
        Long orderId,
        ActiveBlockInfo activeBlock
) {
}
