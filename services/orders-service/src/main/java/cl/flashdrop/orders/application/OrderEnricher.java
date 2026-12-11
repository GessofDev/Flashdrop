package cl.flashdrop.orders.application;

import cl.flashdrop.orders.domain.model.ClientInfo;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.ProductInfo;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Enriquecedor de pedidos para la capa de lectura.
 *
 * <p>El {@link cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.supabase.SupabaseRestOrderRepositoryAdapter}
 * solo conoce las tablas propias de Orders ({@code orders}, {@code order_items}). Este
 * componente aplica, sobre un {@link Order}, la información referencial que proviene de
 * otros servicios mediante los ports de dominio, manteniendo el repositorio libre de
 * dependencias HTTP.</p>
 *
 * <p>Estado pendiente (sin contrato HTTP disponible en C-1..C-7):</p>
 * <ul>
 *   <li>{@code DeliveryInfo}: no hay contrato para obtener el repartidor por su id de delivery
 *       (C-5 es por userId). Se mantiene {@code null} hasta que exista el endpoint.</li>
 *   <li>{@code DeliveryRoute}: no hay contrato para leer la ruta de un pedido. Se mantiene
 *       {@code null} hasta que exista el endpoint.</li>
 * </ul>
 */
@Component
public class OrderEnricher {

    private final CatalogPort catalogPort;
    private final ClientPort clientPort;
    private final DeliveryPort deliveryPort;

    @Autowired
    public OrderEnricher(CatalogPort catalogPort, ClientPort clientPort, DeliveryPort deliveryPort) {
        this.catalogPort = catalogPort;
        this.clientPort = clientPort;
        this.deliveryPort = deliveryPort;
    }

    public OrderEnricher(CatalogPort catalogPort, ClientPort clientPort) {
        this(catalogPort, clientPort, null);
    }

    public void enrich(Order order) {
        if (order == null) {
            return;
        }
        order.setRestaurantInfo(
                catalogPort.findRestaurantById(order.getRestaurantId()).orElse(null));
        order.setClientInfo(
                clientPort.findClientById(order.getClientId()).orElse(null));
        enrichMissingProductSnapshots(order);

        // Sin contrato C-5 (delivery por deliveryId): se mantiene null hasta que exista el endpoint.
        order.setDeliveryInfo(null);
        order.setRoute(deliveryPort != null
                ? deliveryPort.findRouteByOrderId(order.getId()).orElse(null)
                : null);
    }

    /**
     * Enriquece una lista de pedidos de una sola vez: cada local y cada cliente se consultan una vez
     * por lista y no una vez por pedido. La ruta de entrega no se pide: la lista no la muestra
     * (solo el detalle de un pedido la necesita).
     */
    public void enrichAll(Collection<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return;
        }
        Map<UUID, Optional<RestaurantInfo>> restaurants = new HashMap<>();
        Map<UUID, Optional<ClientInfo>> clients = new HashMap<>();
        for (Order order : orders) {
            order.setRestaurantInfo(restaurants
                    .computeIfAbsent(order.getRestaurantId(), catalogPort::findRestaurantById)
                    .orElse(null));
            order.setClientInfo(clients
                    .computeIfAbsent(order.getClientId(), clientPort::findClientById)
                    .orElse(null));
            enrichMissingProductSnapshots(order);
        }
    }

    private void enrichMissingProductSnapshots(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            return;
        }

        List<UUID> missingProductIds = order.getItems().stream()
                .filter(item -> item.getProductName() == null || item.getProductName().isBlank())
                .map(OrderItem::getProductId)
                .distinct()
                .toList();
        if (missingProductIds.isEmpty()) {
            return;
        }

        Map<UUID, ProductInfo> productsById = catalogPort.findProductsByIds(missingProductIds).stream()
                .collect(Collectors.toMap(ProductInfo::getId, Function.identity()));
        order.setItems(order.getItems().stream()
                .map(item -> withMissingSnapshotFromCatalog(item, productsById.get(item.getProductId())))
                .toList());
    }

    private OrderItem withMissingSnapshotFromCatalog(OrderItem item, ProductInfo product) {
        if (product == null || (item.getProductName() != null && !item.getProductName().isBlank())) {
            return item;
        }
        return OrderItem.builder()
                .id(item.getId())
                .productId(item.getProductId())
                .productName(product.getName())
                .productDescription(product.getDescription())
                .productImage(product.getImage())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .lineTotal(item.getLineTotal())
                .build();
    }
}
