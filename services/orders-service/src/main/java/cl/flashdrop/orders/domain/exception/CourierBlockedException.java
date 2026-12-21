package cl.flashdrop.orders.domain.exception;

/** El repartidor esta bloqueado por soporte y no puede tomar pedidos (403, codigo {@code COURIER_BLOCKED}). */
public class CourierBlockedException extends RuntimeException {
    public static final String CODE = "COURIER_BLOCKED";

    public CourierBlockedException() {
        super("Tu cuenta de repartidor está bloqueada, contacta a soporte");
    }
}
