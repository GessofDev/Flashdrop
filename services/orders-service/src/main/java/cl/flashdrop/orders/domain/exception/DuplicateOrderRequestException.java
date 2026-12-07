package cl.flashdrop.orders.domain.exception;

/** Another transaction already created this client's idempotent order. */
public class DuplicateOrderRequestException extends RuntimeException {

    public DuplicateOrderRequestException(Throwable cause) {
        super("El pedido ya fue creado por otra solicitud", cause);
    }
}
