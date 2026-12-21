package com.flashdrop.delivery.domain.exception;

public class DeliveryPersonActiveRouteConflictException extends RuntimeException {

    private final Long deliveryPersonId;
    private final Long orderId;

    public DeliveryPersonActiveRouteConflictException(Long deliveryPersonId, Long orderId) {
        super("Delivery person " + deliveryPersonId + " has an active route for order " + orderId);
        this.deliveryPersonId = deliveryPersonId;
        this.orderId = orderId;
    }

    public Long getDeliveryPersonId() {
        return deliveryPersonId;
    }

    public Long getOrderId() {
        return orderId;
    }
}
