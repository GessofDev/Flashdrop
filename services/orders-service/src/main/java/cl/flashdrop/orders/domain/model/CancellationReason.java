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
    OTRO("Otro motivo");

    private final String message;

    CancellationReason(String message) {
        this.message = message;
    }

    /** {@code true} si la tienda puede elegirlo al rechazar; los demas los pone el sistema. */
    public boolean isStoreReason() {
        return this != NO_COURIER && this != NO_STORE_RESPONSE;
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
