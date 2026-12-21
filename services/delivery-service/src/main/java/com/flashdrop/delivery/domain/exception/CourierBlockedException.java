package com.flashdrop.delivery.domain.exception;

public class CourierBlockedException extends RuntimeException {

    public static final String ERROR_CODE = "COURIER_BLOCKED";

    private final Long deliveryPersonId;

    public CourierBlockedException(Long deliveryPersonId) {
        super("Delivery person " + deliveryPersonId + " is blocked");
        this.deliveryPersonId = deliveryPersonId;
    }

    public Long getDeliveryPersonId() {
        return deliveryPersonId;
    }
}
