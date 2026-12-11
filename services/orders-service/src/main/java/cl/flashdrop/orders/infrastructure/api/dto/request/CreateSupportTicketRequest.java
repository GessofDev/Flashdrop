package cl.flashdrop.orders.infrastructure.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de {@code POST /api/support/tickets}. {@code orderId} acepta el id numerico o el UUID. {@code as} es el
 * rol con que se reporta, solo necesario si la cuenta tiene mas de uno.
 */
public record CreateSupportTicketRequest(
        @Size(max = 40) String orderId,
        @Size(max = 20) String as,
        @NotBlank(message = "La categoria es obligatoria") @Size(max = 30) String category,
        @NotBlank(message = "La descripcion es obligatoria") @Size(max = 1000) String description) {
}
