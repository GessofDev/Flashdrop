package com.flashdrop.delivery.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BlockDeliveryPersonRequest(
        @NotBlank(message = "reason is required")
        @Size(min = 10, max = 500, message = "reason must be between 10 and 500 characters")
        String reason,
        boolean force
) {
}
