package com.flashdrop.delivery.domain.exception;

public class DeliveryPersonStateConflictException extends RuntimeException {

    private final Object currentState;

    public DeliveryPersonStateConflictException(String message, Object currentState) {
        super(message);
        this.currentState = currentState;
    }

    public Object getCurrentState() {
        return currentState;
    }
}
