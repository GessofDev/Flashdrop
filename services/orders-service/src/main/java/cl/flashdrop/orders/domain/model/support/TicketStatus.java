package cl.flashdrop.orders.domain.model.support;

/** Estados de una incidencia. Los nombres calzan con los del portal de soporte. */
public enum TicketStatus {
    ABIERTO,
    EN_ATENCION,
    ESPERANDO_USUARIO,
    RESUELTO,
    CERRADO;

    /** Un ticket activo bloquea abrir otro igual (misma persona, pedido y categoria). */
    public boolean isActive() {
        return this == ABIERTO || this == EN_ATENCION || this == ESPERANDO_USUARIO;
    }
}
