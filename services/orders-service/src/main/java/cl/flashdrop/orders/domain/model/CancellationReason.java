package cl.flashdrop.orders.domain.model;

import lombok.Getter;

/**
 * Motivo por el que el sistema cancela solo un pedido que nadie atendio (F7). El codigo se guarda en
 * {@code orders.cancel_reason}; el mensaje es lo que ve el cliente junto al estado "Cancelado".
 */
@Getter
public enum CancellationReason {

    NO_COURIER("No se encontro un repartidor a tiempo"),
    NO_STORE_RESPONSE("La tienda no respondi\u00f3 a tiempo"),

    // Motivos con los que la tienda rechaza un pedido (F1 del analisis de brechas).
    SIN_STOCK("Sin stock"),
    LOCAL_CERRADO("El local est\u00e1 cerrado"),
    ALTA_DEMANDA("Alta demanda en el local"),
    FUERA_COBERTURA("Fuera de la zona de despacho"),
    OTRO("Otro motivo"),

    // Cancelaciones despues del retiro y por pago vencido: el cliente tambien debe saber por que.
    ANULADO_TRAS_RETIRO("El repartidor anul\u00f3 el pedido despu\u00e9s de retirarlo"),
    CODIGO_AGOTADO("No se pudo verificar la identidad de quien recibe el pedido"),
    PAGO_VENCIDO("El plazo para pagar venci\u00f3");

    private final String message;

    CancellationReason(String message) {
        this.message = message;
    }

    /** {@code true} si la tienda puede elegirlo al rechazar; los demas los pone el sistema o el repartidor. */
    public boolean isStoreReason() {
        return this == SIN_STOCK || this == LOCAL_CERRADO || this == ALTA_DEMANDA
                || this == FUERA_COBERTURA || this == OTRO;
    }

    /** Lee el codigo guardado; {@code null} si no hay motivo o es desconocido. */
    public static CancellationReason fromCode(String code) {
        if (code == null) return null;
        for (CancellationReason reason : values()) {
            if (reason.name().equals(code)) return reason;
        }
        return null;
    }
}
