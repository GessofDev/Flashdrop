package com.flashdrop.delivery.application.port.outbound;

import com.flashdrop.delivery.domain.exception.OrderClaimFailedException;
import com.flashdrop.delivery.domain.exception.OrderReleaseFailedException;

import java.util.List;

/**
 * Outbound port for claiming orders against orders-service.
 *
 * <p>Used only when the feature flag
 * {@code delivery.claim.delegate-to-orders.enabled=true}. The implementation
 * hits {@code POST /api/internal/orders/claim} behind {@code X-Internal-Api-Key}
 * with the wire shape
 * {@code {"userId": <long>, "deliveryPersonId": <long>, "orderIds": [<long>, ...]}}.
 *
 * <p>The {@code userId} is the courier's {@code user_id} (Long from JWT subject),
 * NOT {@code delivery.id}. Delivery supplies both identities after resolving
 * the courier from the JWT, so Orders need not call back into Delivery while
 * the route transaction holds its connection and row locks.
 */
public interface InternalOrdersClientPort {

    /**
     * Notify orders-service that the courier identified by {@code userId} has
     * claimed the given {@code orderIds}. Throws {@link OrderClaimFailedException}
     * on every non-2xx response or network failure.
     */
    void claimOrders(Long userId, Long deliveryPersonId, List<Long> orderIds) throws OrderClaimFailedException;

    /**
     * Releases an assigned order from a blocked courier in both orders-service
     * and delivery-service via {@code POST /api/internal/support/orders/{orderId}/release}.
     * Must be invoked outside any open lock on {@code delivery_routes}.
     */
    void releaseSupportOrder(Long orderId, Long courierId, String reason, String actor, String idempotencyKey)
            throws OrderReleaseFailedException;
}
