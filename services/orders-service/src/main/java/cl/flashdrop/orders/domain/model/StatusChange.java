package cl.flashdrop.orders.domain.model;

import java.time.OffsetDateTime;

/** Un cambio de estado de un pedido. {@code previousStatus} es {@code null} en la creacion. */
public record StatusChange(OrderStatus previousStatus, OrderStatus status, StatusActor actor, OffsetDateTime at) {
}
