package cl.flashdrop.orders.domain.model;

/**
 * Quien produjo un cambio de estado del pedido. A diferencia de {@link Role} incluye {@code SISTEMA}: los cambios
 * automaticos (pago confirmado, plazo vencido, codigo agotado) no los hace ninguna persona.
 */
public enum StatusActor {
    CLIENTE,
    RESTAURANTE,
    REPARTIDOR,
    SOPORTE,
    SISTEMA;

    public static StatusActor from(Role role) {
        return switch (role) {
            case CLIENTE -> CLIENTE;
            case RESTAURANTE -> RESTAURANTE;
            case REPARTIDOR -> REPARTIDOR;
            case SOPORTE -> SOPORTE;
        };
    }
}
