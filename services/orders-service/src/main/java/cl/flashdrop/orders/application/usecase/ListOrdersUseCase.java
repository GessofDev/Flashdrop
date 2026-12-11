package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.application.OrderEnricher;
import cl.flashdrop.orders.domain.exception.ForbiddenOperationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Caso de uso: Listar "Mis pedidos" del usuario autenticado.
 *
 * <p>Cada usuario ve solo lo suyo, según los roles de su token: un Restaurante ve los pedidos
 * de su restaurante y un Cliente ve los pedidos que él hizo. Un usuario con ambos roles ve la
 * unión. Un usuario sin restaurante ni perfil de cliente recibe una lista vacía; nunca se
 * devuelven pedidos ajenos.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ListOrdersUseCase {

    private final OrderRepositoryPort orderRepository;
    private final CatalogPort catalogPort;
    private final ClientPort clientPort;
    private final OrderEnricher enricher;

    /** Del mas nuevo al mas antiguo; un pedido sin fecha va al final. */
    private static final Comparator<Order> NEWEST_FIRST = Comparator.comparing(
            Order::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()));

    @Transactional(readOnly = true)
    public List<Order> execute(UUID currentUserId, Set<Role> currentRoles) {
        return execute(currentUserId, currentRoles, null);
    }

    @Transactional(readOnly = true)
    public List<Order> execute(UUID currentUserId, Set<Role> currentRoles, UUID requestedRestaurantId) {
        return page(currentUserId, currentRoles, requestedRestaurantId, OrderListQuery.all()).orders();
    }

    /**
     * Pedidos visibles para el usuario, filtrados por estado, del mas nuevo al mas antiguo y, si se
     * pide, de a una pagina. Solo los pedidos de la pagina se enriquecen con datos de otros servicios.
     */
    @Transactional(readOnly = true)
    public OrderPage page(UUID currentUserId, Set<Role> currentRoles, UUID requestedRestaurantId,
                          OrderListQuery query) {
        Map<UUID, Order> visible = new LinkedHashMap<>();

        if (currentRoles.contains(Role.RESTAURANTE)) {
            if (requestedRestaurantId != null) {
                if (!catalogPort.checkRestaurantMembership(currentUserId, requestedRestaurantId)) {
                    throw new ForbiddenOperationException("No puedes consultar pedidos de otro restaurante");
                }
                storeOrders(requestedRestaurantId, query).forEach(o -> visible.putIfAbsent(o.getId(), o));
            } else {
                List<UUID> restaurantIds = catalogPort.findOperableRestaurantIdsByUserId(currentUserId);
                if (restaurantIds.isEmpty()) {
                    log.debug("Usuario {} no tiene restaurante asociado", currentUserId);
                } else {
                    for (UUID restaurantId : restaurantIds) {
                        storeOrders(restaurantId, query).forEach(o -> visible.putIfAbsent(o.getId(), o));
                    }
                }
            }
        }

        if (currentRoles.contains(Role.CLIENTE)) {
            clientPort.findClientIdByUserId(currentUserId).ifPresentOrElse(
                    clientId -> orderRepository.findByClientId(clientId)
                            .forEach(o -> visible.putIfAbsent(o.getId(), o)),
                    () -> log.debug("Usuario {} no tiene perfil de cliente", currentUserId));
        }

        List<Order> sorted = visible.values().stream()
                .filter(o -> !query.hasStatusFilter() || query.statuses().contains(o.getStatus()))
                .sorted(NEWEST_FIRST)
                .toList();
        int total = sorted.size();
        List<Order> pageOrders = paginate(sorted, query);
        enricher.enrichAll(pageOrders);
        return new OrderPage(List.copyOf(pageOrders), total);
    }

    private List<Order> storeOrders(UUID restaurantId, OrderListQuery query) {
        return query.hasStatusFilter()
                ? orderRepository.findVisibleToStore(restaurantId, query.statuses())
                : orderRepository.findVisibleToStore(restaurantId);
    }

    private static List<Order> paginate(List<Order> orders, OrderListQuery query) {
        if (!query.isPaged()) {
            return orders;
        }
        int size = Math.min(Math.max(query.size(), 1), OrderListQuery.MAX_SIZE);
        long from = (long) Math.max(query.page() != null ? query.page() : 0, 0) * size;
        if (from >= orders.size()) {
            return List.of();
        }
        return orders.subList((int) from, (int) Math.min(from + size, orders.size()));
    }
}
