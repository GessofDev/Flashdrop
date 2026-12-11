package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.model.Order;

import java.util.List;

/**
 * Pedidos de una pagina y cuantos hay en total (antes de paginar).
 *
 * @param orders pedidos de la pagina, del mas nuevo al mas antiguo
 * @param total  pedidos que cumplen el filtro, sin contar la paginacion
 */
public record OrderPage(List<Order> orders, int total) {
}
