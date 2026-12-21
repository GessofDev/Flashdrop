package cl.flashdrop.orders.domain.model;

import java.util.UUID;

/**
 * Perfil de repartidor tal como lo informa delivery. {@code active=false} es un repartidor bloqueado por soporte:
 * no puede tomar pedidos. Si delivery no informa el campo (version anterior al bloqueo) se trata como activo.
 */
public record CourierProfile(UUID id, boolean active) {
}
