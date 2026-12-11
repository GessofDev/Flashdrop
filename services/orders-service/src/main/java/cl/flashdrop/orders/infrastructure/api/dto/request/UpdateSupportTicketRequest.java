package cl.flashdrop.orders.infrastructure.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Cambios del portal. {@code version} es la que el agente vio: si otro la cambio, 409. */
public record UpdateSupportTicketRequest(
        @NotNull(message = "La version es obligatoria") @PositiveOrZero Long version,
        @Size(max = 20) String status,
        @Size(max = 10) String priority,
        @Size(max = 120) String assignedTo,
        @Size(max = 1000) String resolutionSummary) {
}
