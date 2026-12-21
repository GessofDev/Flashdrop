package cl.flashdrop.orders.domain.exception;

/** La accion de soporte choca con el estado actual del pedido (409): ya se retiro, esta cerrado o es de otro repartidor. */
public class SupportConflictException extends RuntimeException {
    public SupportConflictException(String message) {
        super(message);
    }
}
