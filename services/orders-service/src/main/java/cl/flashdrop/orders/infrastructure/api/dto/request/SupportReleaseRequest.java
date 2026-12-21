package cl.flashdrop.orders.infrastructure.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** {@code courierId} es el id del repartidor en delivery, no su {@code userId}. */
public record SupportReleaseRequest(
        @NotNull(message = "courierId es obligatorio") @Positive(message = "courierId debe ser positivo") Long courierId,
        String reason) {
}
