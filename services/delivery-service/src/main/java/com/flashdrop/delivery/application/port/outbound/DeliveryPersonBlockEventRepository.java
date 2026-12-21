package com.flashdrop.delivery.application.port.outbound;

import java.util.Optional;

public interface DeliveryPersonBlockEventRepository {

    Optional<DeliveryPersonBlockEventRecord> findByDeliveryPersonIdAndActionAndIdempotencyKey(
            Long deliveryPersonId,
            BlockAction action,
            String idempotencyKey);

    Optional<DeliveryPersonBlockEventRecord> findLatestByDeliveryPersonIdAndAction(
            Long deliveryPersonId,
            BlockAction action);

    DeliveryPersonBlockEventRecord save(DeliveryPersonBlockEventRecord event);
}
