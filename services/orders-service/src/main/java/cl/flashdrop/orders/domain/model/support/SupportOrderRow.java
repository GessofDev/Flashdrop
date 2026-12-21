package cl.flashdrop.orders.domain.model.support;

import cl.flashdrop.orders.domain.model.OrderStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Una fila del buscador de pedidos de soporte. Solo lo minimo para ubicar el pedido (Ley 21.719): sin direccion,
 * telefono ni correo. {@code courierId} es el id del repartidor en delivery, no su usuario.
 */
public record SupportOrderRow(UUID orderId, OrderStatus status, OffsetDateTime createdAt, UUID restaurantId,
                              UUID clientId, String commune, UUID courierId, BigDecimal total,
                              String cancelReason, String cancelReasonText) {
}
