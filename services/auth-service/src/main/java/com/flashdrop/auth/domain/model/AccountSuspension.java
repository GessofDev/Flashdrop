package com.flashdrop.auth.domain.model;

import java.time.Instant;

/**
 * Suspensión vigente de una cuenta, puesta desde el portal de soporte.
 *
 * <p>Es independiente de {@code login.status} (que marca la eliminación de la cuenta):
 * una cuenta puede estar activa y suspendida a la vez.
 *
 * @param actor quien suspendió (correo del ejecutivo de soporte, desde X-Support-Actor)
 */
public record AccountSuspension(Long userId, Instant suspendedAt, String reason, String actor) {
}
