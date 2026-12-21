package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Busqueda de pedidos para el portal de soporte. Todos los filtros son opcionales y se combinan. */
public interface SupportOrderSearchPort {

    /**
     * @param clientIds {@code null} = sin filtro; una coleccion vacia no devuelve nada
     * @param from      incluido
     * @param to        excluido
     */
    record Filter(UUID orderId, OrderStatus status, OffsetDateTime from, OffsetDateTime to, UUID restaurantId,
                  UUID courierId, Collection<UUID> clientIds) {
    }

    record Page(List<SupportOrderRow> rows, long totalElements) {
    }

    /** Del mas nuevo al mas antiguo: {@code createdAt} descendente y luego {@code id} descendente. */
    Page search(Filter filter, int page, int size);
}
