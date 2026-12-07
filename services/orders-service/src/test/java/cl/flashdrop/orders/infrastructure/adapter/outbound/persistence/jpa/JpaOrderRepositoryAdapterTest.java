package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.ClientEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataClientRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderDeliveryCodeAttemptRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderItemRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GAP-02 (auditoría 2026-09-04): cobertura real de {@link JpaOrderRepositoryAdapter} contra
 * PostgreSQL (Testcontainers + Flyway V1__init.sql) — el adapter que efectivamente usa el
 * perfil {@code postgres}/{@code default} en producción, antes sin ningún test dedicado.
 * El único test "E2E" existente ({@code OrdersE2ESimulatedTest}) ejercita el camino legacy
 * Supabase, no este.
 */
class JpaOrderRepositoryAdapterTest extends PostgresIntegrationTestSupport {

    @Autowired
    private SpringDataOrderRepository orderRepository;
    @Autowired
    private SpringDataOrderItemRepository orderItemRepository;
    @Autowired
    private SpringDataOrderDeliveryCodeAttemptRepository deliveryCodeAttemptRepository;
    @Autowired
    private SpringDataClientRepository clientRepository;

    private JpaOrderRepositoryAdapter adapter;
    private UUID clientId;
    private UUID restaurantId;

    @BeforeEach
    void setUp() {
        adapter = new JpaOrderRepositoryAdapter(orderRepository, orderItemRepository, deliveryCodeAttemptRepository);

        // orders.client_id tiene FK real hacia client(id) (V1__init.sql) — hace falta un
        // cliente persistido antes de poder guardar una orden, igual que en producción.
        ClientEntity client = clientRepository.save(ClientEntity.builder()
                .userId(System.nanoTime()) // único por test, evita choques con la UNIQUE(user_id)
                .createdAt(OffsetDateTime.now())
                .build());
        clientId = IdConverter.toUuid(client.getId());
        restaurantId = IdConverter.toUuid(7L);
    }

    private Order.OrderBuilder baseOrder() {
        return Order.builder()
                .clientId(clientId)
                .restaurantId(restaurantId)
                .status(OrderStatus.NUEVO_PEDIDO)
                .address("Av. Providencia 1200")
                .subtotal(BigDecimal.valueOf(2000))
                .deliveryFee(BigDecimal.valueOf(2500))
                .total(BigDecimal.valueOf(4500))
                .paymentMethod(PaymentMethod.TARJETA);
    }

    private OrderItem sampleItem(long productId, int quantity, BigDecimal unitPrice) {
        return OrderItem.builder()
                .productId(IdConverter.toUuid(productId))
                .productName("Producto " + productId)
                .productDescription("Descripcion " + productId)
                .productImage("https://example.com/products/" + productId + ".png")
                .quantity(quantity)
                .unitPrice(unitPrice)
                .lineTotal(unitPrice.multiply(BigDecimal.valueOf(quantity)))
                .build();
    }

    // ------------------------------------------------------------------
    // save / findById — persistencia real, incluida la relación order_items
    // ------------------------------------------------------------------

    @Test
    void save_shouldPersistOrderAndItemsAndReturnMappedOrderWithGeneratedId() {
        Order order = baseOrder()
                .items(List.of(sampleItem(101L, 2, BigDecimal.valueOf(1000))))
                .build();

        Order saved = adapter.save(order);

        assertNotNull(saved.getId());
        assertEquals(clientId, saved.getClientId());
        assertEquals(restaurantId, saved.getRestaurantId());
        assertEquals(OrderStatus.NUEVO_PEDIDO, saved.getStatus());
        assertEquals(0, BigDecimal.valueOf(4500).compareTo(saved.getTotal()));
        assertEquals(1, saved.getItems().size());
        assertEquals(IdConverter.toUuid(101L), saved.getItems().get(0).getProductId());
        assertEquals(0, BigDecimal.valueOf(2000).compareTo(saved.getItems().get(0).getLineTotal()));

        // La orden y sus items deben ser recuperables leyendo directo de la BD (no sólo
        // del objeto en memoria que devuelve save()).
        Optional<Order> reloaded = adapter.findById(saved.getId());
        assertTrue(reloaded.isPresent());
        assertEquals(1, reloaded.get().getItems().size());
        assertEquals("Producto 101", reloaded.get().getItems().get(0).getProductName());
        assertEquals("Descripcion 101", reloaded.get().getItems().get(0).getProductDescription());
        assertEquals("https://example.com/products/101.png", reloaded.get().getItems().get(0).getProductImage());
    }

    @Test
    void save_shouldPersistMultipleItemsLinkedToTheSameOrder() {
        Order order = baseOrder()
                .items(List.of(
                        sampleItem(101L, 2, BigDecimal.valueOf(1000)),
                        sampleItem(102L, 1, BigDecimal.valueOf(500))
                ))
                .build();

        Order saved = adapter.save(order);

        assertEquals(2, saved.getItems().size());
    }

    @Test
    void findById_shouldReturnEmptyWhenOrderDoesNotExist() {
        assertTrue(adapter.findById(IdConverter.toUuid(999_999L)).isEmpty());
    }

    @Test
    void findById_shouldReturnEmptyForNullId() {
        assertTrue(adapter.findById(null).isEmpty());
    }

    // ------------------------------------------------------------------
    // findAll — listado y filtro por restaurante
    // ------------------------------------------------------------------

    @Test
    void findAll_shouldFilterByRestaurantIdWhenProvided() {
        UUID otherRestaurant = IdConverter.toUuid(8L);
        adapter.save(baseOrder().items(List.of()).build());
        adapter.save(baseOrder().restaurantId(otherRestaurant).items(List.of()).build());

        List<Order> forRestaurant7 = adapter.findAll(restaurantId);

        assertEquals(1, forRestaurant7.size());
        assertEquals(restaurantId, forRestaurant7.get(0).getRestaurantId());
    }

    @Test
    void findByClientId_shouldReturnOnlyThatClientsOrders() {
        Order mine = adapter.save(baseOrder().items(List.of()).build());
        ClientEntity other = clientRepository.save(ClientEntity.builder()
                .userId(System.nanoTime() + 1).createdAt(OffsetDateTime.now()).build());
        adapter.save(baseOrder().clientId(IdConverter.toUuid(other.getId())).items(List.of()).build());

        List<Order> result = adapter.findByClientId(clientId);

        assertEquals(List.of(mine.getId()), result.stream().map(Order::getId).toList());
        assertTrue(adapter.findByClientId(null).isEmpty());
    }

    @Test
    void countActive_shouldCountOnlyNonTerminalOrdersPerRole() {
        UUID courier = IdConverter.toUuid(9L);
        adapter.save(baseOrder().status(OrderStatus.NUEVO_PEDIDO).items(List.of()).build());
        adapter.save(baseOrder().status(OrderStatus.RETIRADO).deliveryId(courier).items(List.of()).build());
        adapter.save(baseOrder().status(OrderStatus.ENTREGADO).deliveryId(courier).items(List.of()).build());
        adapter.save(baseOrder().status(OrderStatus.CANCELADO).items(List.of()).build());
        adapter.save(baseOrder().status(OrderStatus.RECHAZADO).items(List.of()).build());

        assertEquals(2, adapter.countActiveByClient(clientId));
        assertEquals(2, adapter.countActiveByRestaurant(restaurantId));
        assertEquals(1, adapter.countActiveByDeliveryPerson(courier));
        assertEquals(0, adapter.countActiveByClient(IdConverter.toUuid(999_999L)));
        assertEquals(0, adapter.countActiveByClient(null));
    }

    @Test
    void anonymizeAddressesByClient_shouldBlankOnlyThatClientsAddresses_andBeIdempotent() {
        Order mine = adapter.save(baseOrder().status(OrderStatus.ENTREGADO).items(List.of()).build());
        ClientEntity other = clientRepository.save(ClientEntity.builder()
                .userId(System.nanoTime() + 7).createdAt(OffsetDateTime.now()).build());
        Order theirs = adapter.save(baseOrder().clientId(IdConverter.toUuid(other.getId()))
                .status(OrderStatus.ENTREGADO).items(List.of()).build());

        assertEquals(1, adapter.anonymizeAddressesByClient(clientId));
        assertEquals(0, adapter.anonymizeAddressesByClient(clientId));

        Order reloadedMine = adapter.findById(mine.getId()).orElseThrow();
        assertEquals("", reloadedMine.getAddress());
        assertEquals(OrderStatus.ENTREGADO, reloadedMine.getStatus());
        assertEquals(0, mine.getTotal().compareTo(reloadedMine.getTotal()));
        assertEquals(theirs.getAddress(), adapter.findById(theirs.getId()).orElseThrow().getAddress());
    }

    @Test
    void findAll_shouldReturnAllOrdersWhenRestaurantIdIsNull() {
        adapter.save(baseOrder().items(List.of()).build());
        adapter.save(baseOrder().restaurantId(IdConverter.toUuid(8L)).items(List.of()).build());

        assertEquals(2, adapter.findAll(null).size());
    }

    @Test
    void findAll_shouldReturnEmptyListWhenNoOrdersExist() {
        assertTrue(adapter.findAll(restaurantId).isEmpty());
    }

    // ------------------------------------------------------------------
    // updateStatus
    // ------------------------------------------------------------------

    @Test
    void updateStatus_shouldPersistNewStatus() {
        Order saved = adapter.save(baseOrder().items(List.of()).build());

        adapter.updateStatus(saved.getId(), OrderStatus.PREPARANDO);

        Order reloaded = adapter.findById(saved.getId()).orElseThrow();
        assertEquals(OrderStatus.PREPARANDO, reloaded.getStatus());
    }

    @Test
    void updateStatus_shouldDoNothingWhenOrderDoesNotExist() {
        assertDoesNotThrow(() -> adapter.updateStatus(IdConverter.toUuid(999_999L), OrderStatus.PREPARANDO));
    }

    @Test
    void updateStatusIfCurrent_staleStatus_doesNotOverwriteNewerState() {
        Order saved = adapter.save(baseOrder().status(OrderStatus.NUEVO_PEDIDO).items(List.of()).build());

        assertTrue(adapter.updateStatusIfCurrent(saved.getId(), OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO));
        assertFalse(adapter.updateStatusIfCurrent(saved.getId(), OrderStatus.NUEVO_PEDIDO, OrderStatus.CANCELADO));
        assertEquals(OrderStatus.PREPARANDO, adapter.findById(saved.getId()).orElseThrow().getStatus());
    }

    // ------------------------------------------------------------------
    // claimOrders / countActiveOrdersByDelivery / findByIdsForClaim / findByIds
    // ------------------------------------------------------------------

    /** PR-orders-claim (spec FR-3): el claim solo asigna el repartidor; cada pedido conserva su estado. */
    @Test
    void claimOrders_shouldAssignDeliveryAndPreserveEachOrderStatus() {
        Order order1 = adapter.save(baseOrder().status(OrderStatus.LISTO_PARA_RETIRO).items(List.of()).build());
        Order order2 = adapter.save(baseOrder().status(OrderStatus.PREPARANDO).items(List.of()).build());
        UUID deliveryId = IdConverter.toUuid(9L);

        int updated = adapter.claimOrders(List.of(order1.getId(), order2.getId()), deliveryId);

        assertEquals(2, updated);
        Order reloaded1 = adapter.findById(order1.getId()).orElseThrow();
        Order reloaded2 = adapter.findById(order2.getId()).orElseThrow();
        assertEquals(deliveryId, reloaded1.getDeliveryId());
        assertEquals(deliveryId, reloaded2.getDeliveryId());
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, reloaded1.getStatus());
        assertEquals(OrderStatus.PREPARANDO, reloaded2.getStatus());
    }

    @Test
    void claimOrders_shouldNotStealAnOrderAlreadyAssignedToAnotherDelivery() {
        Order order = adapter.save(baseOrder().status(OrderStatus.LISTO_PARA_RETIRO).items(List.of()).build());
        UUID first = IdConverter.toUuid(9L);
        UUID second = IdConverter.toUuid(10L);

        assertEquals(1, adapter.claimOrders(List.of(order.getId()), first));
        assertEquals(0, adapter.claimOrders(List.of(order.getId()), second));

        assertEquals(first, adapter.findById(order.getId()).orElseThrow().getDeliveryId());
    }

    @Test
    void claimOrders_shouldAssignOnlyTheOrdersThatAreStillFree() {
        Order free = adapter.save(baseOrder().status(OrderStatus.LISTO_PARA_RETIRO).items(List.of()).build());
        Order taken = adapter.save(baseOrder().status(OrderStatus.LISTO_PARA_RETIRO).items(List.of()).build());
        UUID owner = IdConverter.toUuid(9L);
        UUID newcomer = IdConverter.toUuid(10L);
        adapter.claimOrders(List.of(taken.getId()), owner);

        int updated = adapter.claimOrders(List.of(free.getId(), taken.getId()), newcomer);

        assertEquals(1, updated);
        assertEquals(newcomer, adapter.findById(free.getId()).orElseThrow().getDeliveryId());
        assertEquals(owner, adapter.findById(taken.getId()).orElseThrow().getDeliveryId());
    }

    /**
     * Ruta activa = pedidos del repartidor aún no entregados. Como el claim ya no muta a
     * EN_CAMINO, un pedido tomado y todavía no retirado queda en LISTO_PARA_RETIRO y también
     * cuenta (si no, el repartidor podría tomar otro lote antes de terminar su ruta).
     */
    @Test
    void countActiveOrdersByDelivery_shouldCountClaimedNotYetDeliveredOrders() {
        UUID deliveryId = IdConverter.toUuid(9L);
        claimWithStatus(deliveryId, OrderStatus.LISTO_PARA_RETIRO);
        claimWithStatus(deliveryId, OrderStatus.RETIRADO);
        claimWithStatus(deliveryId, OrderStatus.EN_CAMINO);
        // Estos no cuentan: ya entregado / distinto repartidor.
        claimWithStatus(deliveryId, OrderStatus.ENTREGADO);
        claimWithStatus(IdConverter.toUuid(99L), OrderStatus.EN_CAMINO);

        assertEquals(3, adapter.countActiveOrdersByDelivery(deliveryId));
    }

    private void claimWithStatus(UUID deliveryId, OrderStatus status) {
        Order saved = adapter.save(baseOrder().status(status).items(List.of()).build());
        adapter.claimOrders(List.of(saved.getId()), deliveryId);
    }

    // ------------------------------------------------------------------
    // findAvailableForDelivery (PR-orders-available, spec FR-2)
    // ------------------------------------------------------------------

    /** Restaurante propio por test: el contenedor Postgres es compartido entre clases. */
    private static UUID uniqueRestaurantId() {
        return IdConverter.toUuid(1_000_000L + (System.nanoTime() % 1_000_000L));
    }

    private Order saveForRestaurant(UUID restId, OrderStatus status, OffsetDateTime createdAt) {
        return adapter.save(baseOrder().restaurantId(restId).status(status)
                .createdAt(createdAt).items(List.of(sampleItem(101L, 1, BigDecimal.valueOf(2000)))).build());
    }

    @Test
    void findAvailableForDelivery_shouldReturnOnlyReadyAndUnassignedOrdersOfTheRestaurant() {
        UUID restId = uniqueRestaurantId();
        OffsetDateTime t0 = OffsetDateTime.now().minusHours(1);
        Order ready = saveForRestaurant(restId, OrderStatus.LISTO_PARA_RETIRO, t0);
        saveForRestaurant(restId, OrderStatus.NUEVO_PEDIDO, t0);
        saveForRestaurant(restId, OrderStatus.PREPARANDO, t0);
        saveForRestaurant(restId, OrderStatus.RETIRADO, t0);
        saveForRestaurant(uniqueRestaurantId(), OrderStatus.LISTO_PARA_RETIRO, t0);
        // Tomado por un repartidor: sigue en LISTO_PARA_RETIRO (el claim no muta estado) pero ya no está disponible.
        Order claimed = saveForRestaurant(restId, OrderStatus.LISTO_PARA_RETIRO, t0);
        adapter.claimOrders(List.of(claimed.getId()), IdConverter.toUuid(9L));

        List<Order> result = adapter.findAvailableForDelivery(restId, 50);

        assertEquals(List.of(ready.getId()), result.stream().map(Order::getId).toList());
        assertEquals(1, result.get(0).getItems().size(), "debe hidratar los items del pedido");
    }

    @Test
    void findAvailableForDelivery_shouldOrderFifoByCreatedAtAndApplyLimit() {
        UUID restId = uniqueRestaurantId();
        OffsetDateTime base = OffsetDateTime.now().minusHours(5);
        Order third = saveForRestaurant(restId, OrderStatus.LISTO_PARA_RETIRO, base.plusMinutes(30));
        Order first = saveForRestaurant(restId, OrderStatus.LISTO_PARA_RETIRO, base);
        Order second = saveForRestaurant(restId, OrderStatus.LISTO_PARA_RETIRO, base.plusMinutes(10));

        List<UUID> all = adapter.findAvailableForDelivery(restId, 50).stream().map(Order::getId).toList();
        List<UUID> limited = adapter.findAvailableForDelivery(restId, 2).stream().map(Order::getId).toList();

        assertEquals(List.of(first.getId(), second.getId(), third.getId()), all);
        assertEquals(List.of(first.getId(), second.getId()), limited);
    }

    @Test
    void findAvailableForDelivery_shouldReturnEmptyWhenNothingAvailable() {
        assertTrue(adapter.findAvailableForDelivery(uniqueRestaurantId(), 5).isEmpty());
    }

    @Test
    void countActiveOrdersByDelivery_shouldReturnZeroWhenNoActiveOrders() {
        assertEquals(0, adapter.countActiveOrdersByDelivery(IdConverter.toUuid(9L)));
    }

    @Test
    void findByIds_shouldOmitNonExistentIdsAndKeepExistingOnes() {
        Order saved = adapter.save(baseOrder().items(List.of()).build());

        List<Order> result = adapter.findByIds(List.of(saved.getId(), IdConverter.toUuid(999_999L)));

        assertEquals(1, result.size());
        assertEquals(saved.getId(), result.get(0).getId());
    }

    @Test
    void findByIds_shouldReturnEmptyListForEmptyInput() {
        assertTrue(adapter.findByIds(List.of()).isEmpty());
        assertTrue(adapter.findByIds(null).isEmpty());
    }

    // ------------------------------------------------------------------
    // Pago (spec 4.1): estado Pendiente de pago, idempotencia y plazos
    // ------------------------------------------------------------------

    @Test
    void save_shouldPersistAndReadBackPaymentFields() {
        OffsetDateTime payBy = OffsetDateTime.now().plusMinutes(15).withNano(0);
        OffsetDateTime storeBy = OffsetDateTime.now().plusMinutes(25).withNano(0);

        Order saved = adapter.save(baseOrder().status(OrderStatus.PENDIENTE_PAGO).idempotencyKey("key-1")
                .paymentExpiresAt(payBy).storeResponseDueAt(storeBy).items(List.of()).build());

        Order found = adapter.findById(saved.getId()).orElseThrow();
        assertEquals(OrderStatus.PENDIENTE_PAGO, found.getStatus());
        assertEquals("key-1", found.getIdempotencyKey());
        assertEquals(0, payBy.compareTo(found.getPaymentExpiresAt()));
        assertEquals(0, storeBy.compareTo(found.getStoreResponseDueAt()));
    }

    @Test
    void save_shouldLeavePaymentFieldsNullForOrdersWithoutThem() {
        Order saved = adapter.save(baseOrder().items(List.of()).build());

        Order found = adapter.findById(saved.getId()).orElseThrow();
        assertNull(found.getIdempotencyKey());
        assertNull(found.getPaymentExpiresAt());
        assertNull(found.getStoreResponseDueAt());
    }

    @Test
    void findByClientIdAndIdempotencyKey_shouldReturnTheSameOrderForTheSameKey() {
        Order saved = adapter.save(baseOrder().idempotencyKey("retry-key")
                .items(List.of(sampleItem(1L, 1, BigDecimal.valueOf(2000)))).build());

        Optional<Order> found = adapter.findByClientIdAndIdempotencyKey(clientId, "retry-key");

        assertTrue(found.isPresent());
        assertEquals(saved.getId(), found.get().getId());
        assertEquals(1, found.get().getItems().size());
    }

    @Test
    void findByClientIdAndIdempotencyKey_shouldNotMatchOtherKeysOrBlankKeys() {
        adapter.save(baseOrder().idempotencyKey("retry-key").items(List.of()).build());

        assertTrue(adapter.findByClientIdAndIdempotencyKey(clientId, "other-key").isEmpty());
        assertTrue(adapter.findByClientIdAndIdempotencyKey(clientId, null).isEmpty());
        assertTrue(adapter.findByClientIdAndIdempotencyKey(clientId, " ").isEmpty());
        assertTrue(adapter.findByClientIdAndIdempotencyKey(null, "retry-key").isEmpty());
    }

    @Test
    void save_shouldRejectASecondOrderWithTheSameClientAndKey() {
        adapter.save(baseOrder().idempotencyKey("dup").items(List.of()).build());

        assertThrows(cl.flashdrop.orders.domain.exception.DuplicateOrderRequestException.class, () -> {
            adapter.save(baseOrder().idempotencyKey("dup").items(List.of()).build());
            orderRepository.flush();
        });
    }

    @Test
    void findVisibleToStore_shouldHidePendingPaymentOrders() {
        Order paid = adapter.save(baseOrder().status(OrderStatus.NUEVO_PEDIDO).items(List.of()).build());
        adapter.save(baseOrder().status(OrderStatus.PENDIENTE_PAGO).items(List.of()).build());

        List<Order> visible = adapter.findVisibleToStore(restaurantId);

        assertEquals(1, visible.size());
        assertEquals(paid.getId(), visible.get(0).getId());
        // El cliente, en cambio, si ve su pedido pendiente.
        assertEquals(2, adapter.findByClientId(clientId).size());
    }

    @Test
    void findAvailableForDelivery_shouldNeverReturnPendingPaymentOrders() {
        adapter.save(baseOrder().status(OrderStatus.PENDIENTE_PAGO).items(List.of()).build());

        assertTrue(adapter.findAvailableForDelivery(restaurantId, 10).isEmpty());
    }

    @Test
    void countActive_shouldCountPendingPaymentForTheClientButNotForStoreOrDelivery() {
        UUID deliveryId = IdConverter.toUuid(9L);
        adapter.save(baseOrder().status(OrderStatus.PENDIENTE_PAGO).deliveryId(deliveryId).items(List.of()).build());

        assertEquals(1, adapter.countActiveByClient(clientId));
        assertEquals(0, adapter.countActiveByRestaurant(restaurantId));
        assertEquals(0, adapter.countActiveByDeliveryPerson(deliveryId));
    }

    @Test
    void findByIdsForClaim_shouldBehaveLikeFindByIds() {
        Order saved = adapter.save(baseOrder().items(List.of()).build());

        List<Order> result = adapter.findByIdsForClaim(List.of(saved.getId()));

        assertEquals(1, result.size());
    }
}
