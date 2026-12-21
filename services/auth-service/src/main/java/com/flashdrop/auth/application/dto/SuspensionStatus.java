package com.flashdrop.auth.application.dto;

import java.time.Instant;

/**
 * Estado de suspensión de una cuenta para el portal de soporte. Si no está suspendida,
 * suspendedAt, reason y actor van en null.
 */
public record SuspensionStatus(Long userId, boolean suspended, Instant suspendedAt, String reason, String actor) {
}
