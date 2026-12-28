package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.model.StatusChange;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Linea de tiempo de estados de un pedido. {@link #record} se llama en la misma transaccion que el cambio de estado
 * y solo cuando ese cambio se aplico: si el cambio se deshace, el registro tambien.
 */
public interface OrderStatusHistoryPort {

    void record(UUID orderId, OrderStatus previous, OrderStatus status, StatusActor actor, OffsetDateTime at);

    /** Del mas antiguo al mas nuevo. Vacia para los pedidos anteriores al historial. */
    List<StatusChange> findByOrderId(UUID orderId);

    /**
     * Loads status change timelines for the given orders in a single query, grouped by order ID
     * and ordered oldest to newest within each order.
     */
    default Map<UUID, List<StatusChange>> findByOrderIds(Collection<UUID> orderIds) {
        return Map.of();
    }
}
