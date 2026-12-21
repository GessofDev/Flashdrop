package com.flashdrop.delivery.domain.exception;

import org.springframework.http.HttpStatus;

public class OrderReleaseFailedException extends RuntimeException {

    private final HttpStatus status;

    public OrderReleaseFailedException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
