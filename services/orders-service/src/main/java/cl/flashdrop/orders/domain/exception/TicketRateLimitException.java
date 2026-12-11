package cl.flashdrop.orders.domain.exception;

/** Demasiados tickets o mensajes en poco tiempo (429). */
public class TicketRateLimitException extends RuntimeException {
    public TicketRateLimitException(String message) {
        super(message);
    }
}
