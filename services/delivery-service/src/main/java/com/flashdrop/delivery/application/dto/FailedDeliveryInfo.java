package com.flashdrop.delivery.application.dto;

import java.time.Instant;

public record FailedDeliveryInfo(
        Long orderId,
        Instant fecha,
        String motivo
) {
}
