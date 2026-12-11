package cl.flashdrop.orders.infrastructure.api.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 409 de soporte. {@code existingTicketId} va cuando ya hay un ticket activo igual: la app lo abre. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TicketConflictResponse(int status, String error, String message, Long existingTicketId) {
}
