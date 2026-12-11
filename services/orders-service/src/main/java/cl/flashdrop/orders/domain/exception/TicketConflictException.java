package cl.flashdrop.orders.domain.exception;

/** Transicion no permitida, ticket duplicado o version desactualizada (409). */
public class TicketConflictException extends RuntimeException {

    /** Ticket activo que ya existe, para que la app lo abra en vez de crear otro. */
    private final Long existingTicketId;

    public TicketConflictException(String message) {
        this(message, null);
    }

    public TicketConflictException(String message, Long existingTicketId) {
        super(message);
        this.existingTicketId = existingTicketId;
    }

    public Long getExistingTicketId() {
        return existingTicketId;
    }
}
