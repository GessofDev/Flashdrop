package com.flashdrop.auth.domain.model;

import java.time.Instant;

/**
 * Confirmation token for login email change. Only the SHA-256 hash is stored;
 * the raw token is sent solely to the requested {@code targetEmail}.
 */
public record EmailChangeToken(Long userId, String tokenHash, String targetEmail, Instant expiresAt) {
}
