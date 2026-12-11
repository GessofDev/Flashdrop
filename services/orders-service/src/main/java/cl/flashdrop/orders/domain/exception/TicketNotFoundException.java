package cl.flashdrop.orders.domain.exception;

/**
 * Ticket o pedido inexistente, o que no le corresponde a quien pregunta (404). Se usa lo mismo en ambos casos
 * para no revelar que existe.
 */
public class TicketNotFoundException extends RuntimeException {
    public TicketNotFoundException(String message) {
        super(message);
    }
}
