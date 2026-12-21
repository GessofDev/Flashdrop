package com.flashdrop.delivery.application.port.outbound;

import java.time.Instant;

public record DeliveryPersonBlockEventRecord(
        Long id,
        Long deliveryPersonId,
        BlockAction action,
        String reason,
        String actor,
        String idempotencyKey,
        Instant createdAt
) {
}
