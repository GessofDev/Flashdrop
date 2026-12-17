package com.flashdrop.delivery.application.port.outbound;

/** Public name fields only; email and phone from auth-service are never retained. */
public record UserNameSummary(Long id, String name, String lastName) {
}
