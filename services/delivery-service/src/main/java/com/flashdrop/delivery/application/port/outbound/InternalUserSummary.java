package com.flashdrop.delivery.application.port.outbound;

/** Public courier summary returned by auth-service search; email and phone are never retained. */
public record InternalUserSummary(Long id, String name, String lastName) {
}
