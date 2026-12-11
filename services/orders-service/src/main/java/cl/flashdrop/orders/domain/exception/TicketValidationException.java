package cl.flashdrop.orders.domain.exception;

/** Datos de un ticket que no cumplen las reglas (400). */
public class TicketValidationException extends RuntimeException {
    public TicketValidationException(String message) {
        super(message);
    }
}
