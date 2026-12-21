package com.flashdrop.delivery.application.dto;

import java.util.List;

public record SupportDeliveryPersonDetailResponse(
        Long id,
        String userId,
        String nombre,
        String estado,
        long entregas30d,
        long cancelaciones7d,
        Long orderId,
        ActiveBlockInfo activeBlock,
        List<FailedDeliveryInfo> recentFailedDeliveries
) {
}
