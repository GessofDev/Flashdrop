package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.OrderStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Conteos de pedidos de un comercio para las metricas de soporte. */
public interface SupportMetricsPort {

    /** Cuantos pedidos hay en ese estado con ese motivo ({@code null} si no tienen). */
    record Count(OrderStatus status, String reason, long count) {
    }

    /**
     * Cuenta los pedidos pagados del comercio creados entre {@code from} (incluido) y {@code to} (excluido),
     * agrupados por estado y motivo, en una sola consulta. Deja fuera los "Pendiente de pago" y los "Cancelado" que
     * nunca tuvieron un pago aprobado: nadie los pago, no son pedidos que el comercio haya podido atender.
     */
    List<Count> countPaidOrders(UUID restaurantId, OffsetDateTime from, OffsetDateTime to);
}
