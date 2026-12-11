package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.model.OrderStatus;

import java.util.Set;

/**
 * Filtros opcionales de "Mis pedidos". Sin filtros se devuelven todos los pedidos visibles, como antes.
 *
 * @param statuses solo los pedidos en esos estados; {@code null} o vacio = todos
 * @param page     pagina que se pide, desde 0; solo cuenta junto con {@code size}
 * @param size     pedidos por pagina; {@code null} = sin paginar
 */
public record OrderListQuery(Set<OrderStatus> statuses, Integer page, Integer size) {

    public static final int MAX_SIZE = 100;

    public static OrderListQuery all() {
        return new OrderListQuery(null, null, null);
    }

    public boolean hasStatusFilter() {
        return statuses != null && !statuses.isEmpty();
    }

    public boolean isPaged() {
        return size != null;
    }
}
