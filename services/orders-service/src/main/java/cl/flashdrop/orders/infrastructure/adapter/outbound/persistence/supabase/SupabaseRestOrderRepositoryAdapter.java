package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.supabase;

import cl.flashdrop.orders.domain.model.*;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.persistence.dto.OrderItemRow;
import cl.flashdrop.orders.infrastructure.persistence.dto.OrderRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Adaptador REST a Supabase (PostgREST) para las tablas PROPIAS de Orders:
 * {@code orders} y {@code order_items}.
 *
 * <p>No accede a tablas externas (products, restaurant, users, delivery, delivery_routes);
 * esas consultas se resuelven vía los adaptadores HTTP ({@code Catalog}, {@code Auth}, {@code Delivery}).</p>
 */
import org.springframework.context.annotation.Profile;

@Repository
@Profile("supabase")
@RequiredArgsConstructor
public class SupabaseRestOrderRepositoryAdapter implements OrderRepositoryPort {

    private final RestClient supabaseRestClient;

    @Override
    public Order save(Order order) {
        OrderRow savedOrder = saveOrder(order);
        List<OrderItemRow> savedItems = saveOrderItems(savedOrder.id(), order.getItems());
        return mapToOrder(savedOrder, savedItems);
    }

    @Override
    public Optional<Order> findById(UUID id) {
        long rawId = IdConverter.toLong(id);
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("id", "eq." + rawId)
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null || rows.length == 0) return Optional.empty();
        OrderRow row = rows[0];
        OrderItemRow[] itemRows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/order_items")
                        .queryParam("order_id", "eq." + rawId)
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderItemRow[].class);
        List<OrderItemRow> items = itemRows != null ? Arrays.asList(itemRows) : List.of();
        return Optional.of(mapToOrder(row, items));
    }

    @Override
    public List<Order> findAll(UUID restaurantId) {
        String select = "*";
        OrderRow[] rows;
        if (restaurantId != null) {
            rows = supabaseRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/orders")
                            .queryParam("restaurant_id", "eq." + IdConverter.toLong(restaurantId))
                            .queryParam("select", select)
                            .queryParam("order", "id.desc")
                            .build())
                    .retrieve()
                    .body(OrderRow[].class);
        } else {
            rows = supabaseRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/orders")
                            .queryParam("select", select)
                            .queryParam("order", "id.desc")
                            .build())
                    .retrieve()
                    .body(OrderRow[].class);
        }
        if (rows == null) return List.of();
        return Arrays.stream(rows).map(r -> mapToOrder(r, List.of())).collect(Collectors.toList());
    }

    @Override
    public List<Order> findVisibleToStore(UUID restaurantId) {
        if (restaurantId == null) return List.of();
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("restaurant_id", "eq." + IdConverter.toLong(restaurantId))
                        .queryParam("status", "neq." + OrderStatus.PENDIENTE_PAGO.getValue())
                        .queryParam("select", "*")
                        .queryParam("order", "id.desc")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null) return List.of();
        return Arrays.stream(rows).map(r -> mapToOrder(r, List.of())).collect(Collectors.toList());
    }

    @Override
    public Optional<Order> findByClientIdAndIdempotencyKey(UUID clientId, String idempotencyKey) {
        throw new UnsupportedOperationException("Pagos e idempotencia no soportados en el perfil supabase");
    }

    @Override
    public List<Order> findByClientId(UUID clientId) {
        if (clientId == null) return List.of();
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("client_id", "eq." + IdConverter.toLong(clientId))
                        .queryParam("select", "*")
                        .queryParam("order", "id.desc")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null) return List.of();
        return Arrays.stream(rows).map(r -> mapToOrder(r, List.of())).collect(Collectors.toList());
    }

    @Override
    public Optional<Order> findByIdForUpdate(UUID id) {
        throw new UnsupportedOperationException("Entrega con codigo no soportada en el perfil supabase");
    }

    @Override
    public void updateDeliveryCodeState(Order order) {
        throw new UnsupportedOperationException("Entrega con codigo no soportada en el perfil supabase");
    }

    @Override
    public void recordDeliveryCodeAttempt(UUID orderId, UUID deliveryId, int codeVersion, boolean success) {
        throw new UnsupportedOperationException("Entrega con codigo no soportada en el perfil supabase");
    }

    private int countActive(String column, UUID id) {
        return countActive(column, id, "not.in.(Entregado,Cancelado,Rechazado)");
    }

    /** Tienda y repartidor no cuentan como "en curso" un pedido que aun espera el pago. */
    private int countActiveForOperator(String column, UUID id) {
        return countActive(column, id, "not.in.(Entregado,Cancelado,Rechazado,\"Pendiente de pago\")");
    }

    private int countActive(String column, UUID id, String statusFilter) {
        if (id == null) return 0;
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam(column, "eq." + IdConverter.toLong(id))
                        .queryParam("status", statusFilter)
                        .queryParam("select", "id")
                        .queryParam("limit", "1000")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        return rows == null ? 0 : rows.length;
    }

    @Override
    public int countActiveByClient(UUID clientId) {
        return countActive("client_id", clientId);
    }

    @Override
    public int countActiveByRestaurant(UUID restaurantId) {
        return countActiveForOperator("restaurant_id", restaurantId);
    }

    @Override
    public int countActiveByDeliveryPerson(UUID deliveryId) {
        return countActiveForOperator("delivery_id", deliveryId);
    }

    @Override
    public int anonymizeAddressesByClient(UUID clientId) {
        if (clientId == null) return 0;
        OrderRow[] updated = supabaseRestClient.patch()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("client_id", "eq." + IdConverter.toLong(clientId))
                        .queryParam("select", "id")
                        .build())
                .header("Prefer", "return=representation")
                .body(Map.of("address", ""))
                .retrieve()
                .body(OrderRow[].class);
        return updated == null ? 0 : updated.length;
    }

    @Override
    public void updateStatus(UUID orderId, OrderStatus status) {
        long rawId = IdConverter.toLong(orderId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.getValue());
        supabaseRestClient.patch()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("id", "eq." + rawId)
                        .build())
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public boolean updateStatusIfCurrent(UUID orderId, OrderStatus expected, OrderStatus status) {
        OrderRow[] updated = supabaseRestClient.patch()
                .uri(uriBuilder -> uriBuilder.path("/orders")
                        .queryParam("id", "eq." + IdConverter.toLong(orderId))
                        .queryParam("status", "eq." + expected.getValue())
                        .queryParam("select", "id").build())
                .header("Prefer", "return=representation")
                .body(Map.of("status", status.getValue()))
                .retrieve().body(OrderRow[].class);
        return updated != null && updated.length == 1;
    }

    @Override
    public int claimOrders(List<UUID> orderIds, UUID deliveryId) {
        long rawDeliveryId = IdConverter.toLong(deliveryId);
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).collect(Collectors.toList());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("delivery_id", rawDeliveryId);
        String inClause = rawIds.stream().map(Object::toString).collect(Collectors.joining(","));
        // Condicional (delivery_id=is.null) y devolviendo las filas actualizadas: solo se asigna lo
        // que seguía libre y el conteo es real, no el de lo solicitado.
        OrderRow[] updated = supabaseRestClient.patch()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("id", "in.(" + inClause + ")")
                        .queryParam("delivery_id", "is.null")
                        .queryParam("select", "id")
                        .build())
                .header("Prefer", "return=representation")
                .body(body)
                .retrieve()
                .body(OrderRow[].class);
        return updated != null ? updated.length : 0;
    }

    @Override
    public int countActiveOrdersByDelivery(UUID deliveryId) {
        long rawId = IdConverter.toLong(deliveryId);
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("delivery_id", "eq." + rawId)
                        .queryParam("status", "in.(Listo para retiro,En camino,Retirado)")
                        .queryParam("select", "id")
                        .queryParam("limit", "1000")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        return rows != null ? rows.length : 0;
    }

    @Override
    public List<Order> findByIdsForClaim(List<UUID> orderIds) {
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).collect(Collectors.toList());
        String inClause = rawIds.stream().map(Object::toString).collect(Collectors.joining(","));
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("id", "in.(" + inClause + ")")
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null) return List.of();
        return Arrays.stream(rows).map(r -> mapToOrder(r, List.of())).collect(Collectors.toList());
    }

    @Override
    public List<Order> findByIds(List<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) return List.of();
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).collect(Collectors.toList());
        String inClause = rawIds.stream().map(Object::toString).collect(Collectors.joining(","));
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("id", "in.(" + inClause + ")")
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null) return List.of();
        List<UUID> idList = orderIds.stream().map(IdConverter::toLong).map(IdConverter::toUuid).collect(Collectors.toList());
        Set<UUID> idSet = new HashSet<>(idList);
        return Arrays.stream(rows)
                .map(r -> mapToOrder(r, List.of()))
                .filter(o -> idSet.contains(o.getId()))
                .collect(Collectors.toList());
    }

    @Override
    public List<Order> findAvailableForDelivery(UUID restaurantId, int limit) {
        if (restaurantId == null || limit < 1) return List.of();
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("restaurant_id", "eq." + IdConverter.toLong(restaurantId))
                        .queryParam("status", "eq." + OrderStatus.LISTO_PARA_RETIRO.getValue())
                        .queryParam("delivery_id", "is.null")
                        .queryParam("select", "*")
                        .queryParam("order", "created_at.asc")
                        .queryParam("limit", String.valueOf(limit))
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null) return List.of();
        return Arrays.stream(rows).map(r -> mapToOrder(r, List.of())).collect(Collectors.toList());
    }

    @Override
    public List<Order> findByRestaurantAndStatusAndCreatedAtBetween(
            UUID restaurantId, Collection<OrderStatus> statuses, OffsetDateTime from, OffsetDateTime to) {
        if (restaurantId == null || statuses == null || statuses.isEmpty() || from == null || to == null) {
            return List.of();
        }
        String inStatuses = statuses.stream().map(OrderStatus::getValue).collect(Collectors.joining(","));
        // toInstant(): ISO en UTC con "Z", sin el "+" del offset que en un query string se lee como espacio.
        OrderRow[] rows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/orders")
                        .queryParam("restaurant_id", "eq." + IdConverter.toLong(restaurantId))
                        .queryParam("status", "in.(" + inStatuses + ")")
                        .queryParam("created_at", "gte." + from.toInstant(), "lte." + to.toInstant())
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderRow[].class);
        if (rows == null || rows.length == 0) return List.of();

        // Los items hacen falta para el ranking de productos del resumen de ventas.
        String inIds = Arrays.stream(rows).map(r -> r.id().toString()).collect(Collectors.joining(","));
        OrderItemRow[] itemRows = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/order_items")
                        .queryParam("order_id", "in.(" + inIds + ")")
                        .queryParam("select", "*")
                        .build())
                .retrieve()
                .body(OrderItemRow[].class);
        Map<Long, List<OrderItemRow>> itemsByOrderId = itemRows == null ? Map.of()
                : Arrays.stream(itemRows).collect(Collectors.groupingBy(OrderItemRow::orderId));
        return Arrays.stream(rows)
                .map(r -> mapToOrder(r, itemsByOrderId.getOrDefault(r.id(), List.of())))
                .collect(Collectors.toList());
    }

    // ------ private helpers ------

    private OrderRow saveOrder(Order order) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client_id", IdConverter.toLong(order.getClientId()));
        body.put("restaurant_id", IdConverter.toLong(order.getRestaurantId()));
        if (order.getDeliveryId() != null) body.put("delivery_id", IdConverter.toLong(order.getDeliveryId()));
        body.put("status", order.getStatus().getValue());
        body.put("address", order.getAddress());
        body.put("subtotal", order.getSubtotal());
        body.put("delivery_fee", order.getDeliveryFee());
        body.put("total", order.getTotal());
        body.put("payment_method", order.getPaymentMethod().getValue());

        OrderRow[] result = supabaseRestClient.post()
                .uri("/orders")
                .header("Prefer", "return=representation")
                .body(body)
                .retrieve()
                .body(OrderRow[].class);
        if (result == null || result.length == 0)
            throw new IllegalStateException("Error al crear orden en Supabase");
        return result[0];
    }

    private List<OrderItemRow> saveOrderItems(Long orderId, List<OrderItem> items) {
        List<Map<String, Object>> itemBodies = items.stream().map(item -> {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("order_id", orderId);
            b.put("product_id", IdConverter.toLong(item.getProductId()));
            b.put("quantity", item.getQuantity());
            b.put("unit_price", item.getUnitPrice());
            b.put("total", item.getLineTotal());
            return b;
        }).collect(Collectors.toList());

        OrderItemRow[] result = supabaseRestClient.post()
                .uri("/order_items")
                .header("Prefer", "return=representation")
                .body(itemBodies)
                .retrieve()
                .body(OrderItemRow[].class);
        if (result == null) return List.of();
        return Arrays.asList(result);
    }

    private Order mapToOrder(OrderRow row, List<OrderItemRow> itemRows) {
        List<OrderItem> items = itemRows.stream()
                .map(ir -> OrderItem.builder()
                        .id(IdConverter.toUuid(ir.id()))
                        .productId(IdConverter.toUuid(ir.productId()))
                        .quantity(ir.quantity())
                        .unitPrice(ir.unitPrice())
                        .lineTotal(ir.total())
                        .build())
                .collect(Collectors.toList());

        return Order.builder()
                .id(IdConverter.toUuid(row.id()))
                .clientId(IdConverter.toUuid(row.clientId()))
                .restaurantId(IdConverter.toUuid(row.restaurantId()))
                .deliveryId(row.deliveryId() != null ? IdConverter.toUuid(row.deliveryId()) : null)
                .status(OrderStatus.fromValue(row.status()))
                .address(row.address())
                .subtotal(row.subtotal())
                .deliveryFee(row.deliveryFee())
                .total(row.total())
                .paymentMethod(PaymentMethod.fromValue(row.paymentMethod()))
                .createdAt(row.createdAt())
                .items(items)
                .build();
    }

    @Override
    public List<Order> findByRestaurantAndCreatedAtBetween(
            UUID restaurantId, java.time.OffsetDateTime from, java.time.OffsetDateTime to) {
        throw new UnsupportedOperationException("Restaurant stats date-range query is not supported on Supabase adapter");
    }

    @Override
    public List<Order> findHeadersByRestaurantAndCreatedAtBetween(
            UUID restaurantId, java.time.OffsetDateTime from, java.time.OffsetDateTime to) {
        throw new UnsupportedOperationException("Restaurant stats header query is not supported on Supabase adapter");
    }

    @Override
    public java.util.Set<UUID> findClientIdsOrderedBefore(
            UUID restaurantId, java.time.OffsetDateTime before, java.util.Collection<UUID> clientIds) {
        throw new UnsupportedOperationException("Prior client lookup is not supported on Supabase adapter");
    }
}
