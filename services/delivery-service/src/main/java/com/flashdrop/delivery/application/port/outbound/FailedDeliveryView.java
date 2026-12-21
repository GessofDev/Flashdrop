package com.flashdrop.delivery.application.port.outbound;

import java.time.Instant;

public record FailedDeliveryView(
        Long orderId,
        Instant failedAt,
        String reason
) {
}
