package com.flashdrop.delivery.application.dto;

import java.time.Instant;

public record ActiveBlockInfo(
        String reason,
        Instant blockedAt,
        String actor
) {
}
