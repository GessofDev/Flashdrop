package cl.flashdrop.orders;

import cl.flashdrop.orders.application.command.CreateOrderCommand;
import cl.flashdrop.orders.application.dto.CreatedOrderResult;
import cl.flashdrop.orders.application.usecase.CreateOrderUseCase;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.ProductInfo;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.payment.FakePaymentGateway;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.JpaOrderRepositoryAdapter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "orders.delivery-code.secret=idempotency-test-secret",
        "internal.api.key=idempotency-test-key",
        "flashdrop.orders.timeouts.store-response-enabled=false",
        "flashdrop.orders.timeouts.courier-wait-delay-ms=3600000",
        "flashdrop.orders.recovery.pending-operations-delay-ms=3600000"
})
class OrderCreationIdempotencyIT {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("orders_idempotency").withUsername("orders_test").withPassword("orders_test");

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockBean private CatalogPort catalog;
    @MockBean private DeliveryPort delivery;
    @MockBean private EventPublisherPort events;
    @SpyBean private JpaOrderRepositoryAdapter orders;
    @SpyBean private FakePaymentGateway gateway;
    @Autowired private ClientPort clients;
    @Autowired private CreateOrderUseCase createOrder;
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void createOrder_invalidQuantity_doesNotPersistOrderItemsOrPayment(int quantity) {
        long orderCount = jdbc.queryForObject("SELECT count(*) FROM orders", Long.class);
        long itemCount = jdbc.queryForObject("SELECT count(*) FROM order_items", Long.class);
        long paymentCount = jdbc.queryForObject("SELECT count(*) FROM payments", Long.class);
        clearInvocations(orders, gateway, catalog, delivery, events);
        CreateOrderCommand invalid = CreateOrderCommand.builder().userId(IdConverter.toUuid(8002L))
                .clientProfileAllowed(true).address("Synthetic address").paymentMethod("Tarjeta")
                .items(List.of(CreateOrderCommand.ItemRequest.builder()
                        .productId(IdConverter.toUuid(5L)).quantity(quantity).build())).build();

        var failure = assertThrows(cl.flashdrop.orders.domain.exception.OrderDomainException.class,
                () -> createOrder.execute(invalid));

        assertEquals("La cantidad debe ser mayor a 0", failure.getMessage());
        assertEquals(orderCount, jdbc.queryForObject("SELECT count(*) FROM orders", Long.class));
        assertEquals(itemCount, jdbc.queryForObject("SELECT count(*) FROM order_items", Long.class));
        assertEquals(paymentCount, jdbc.queryForObject("SELECT count(*) FROM payments", Long.class));
        verifyNoInteractions(orders, gateway, catalog, delivery, events);
    }

    @Test
    void createOrder_concurrentIdenticalKey_returnsOneOrderAndPayment() throws Exception {
        UUID user = IdConverter.toUuid(8001L);
        UUID client = clients.findOrCreateClientIdByUserId(user);
        UUID product = IdConverter.toUuid(5L);
        UUID restaurant = IdConverter.toUuid(2L);
        String key = "concurrent-order";

        when(catalog.findProductsByIds(List.of(product))).thenReturn(List.of(ProductInfo.builder()
                .id(product).restaurantId(restaurant).name("Test product").available(true)
                .price(new BigDecimal("10990")).dimension(1).build()));
        when(catalog.findRestaurantById(restaurant)).thenReturn(Optional.of(RestaurantInfo.builder()
                .restaurantId(restaurant).name("Test restaurant").address("Test street 1")
                .latitude(new BigDecimal("-33.45")).longitude(new BigDecimal("-70.66"))
                .deliveryRadiusKm(new BigDecimal("5")).build()));

        // Both transactions must observe an absent order before either may insert it.
        CountDownLatch bothLookedUp = new CountDownLatch(2);
        AtomicInteger lookups = new AtomicInteger();
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Optional<Order> result = (Optional<Order>) invocation.callRealMethod();
            if (lookups.incrementAndGet() <= 2) {
                assertTrue(result.isEmpty());
                bothLookedUp.countDown();
                assertTrue(bothLookedUp.await(15, TimeUnit.SECONDS), "Both creation requests must overlap");
            }
            return result;
        }).when(orders).findByClientIdAndIdempotencyKey(client, key);

        CreateOrderCommand command = CreateOrderCommand.builder().userId(user).clientProfileAllowed(true)
                .address("Test street 123").commune("Santiago").paymentMethod("Tarjeta").idempotencyKey(key)
                .deliveryLatitude(new BigDecimal("-33.451")).deliveryLongitude(new BigDecimal("-70.66"))
                .items(List.of(CreateOrderCommand.ItemRequest.builder().productId(product).quantity(1).build()))
                .build();

        clearInvocations(gateway);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> createOrder.execute(command));
            var second = pool.submit(() -> createOrder.execute(command));
            CreatedOrderResult a = first.get(30, TimeUnit.SECONDS);
            CreatedOrderResult b = second.get(30, TimeUnit.SECONDS);

            assertEquals(a.id(), b.id());
            assertNotNull(a.paymentId());
            assertEquals(a.paymentId(), b.paymentId());
            assertEquals(a.paymentUrl(), b.paymentUrl());
            assertEquals(a.deliveryCode(), b.deliveryCode());
            assertEquals("Pendiente de pago", a.status());
            assertEquals(a.status(), b.status());
            assertEquals(0, a.total().compareTo(b.total()));

            Long orderId = IdConverter.toLong(a.id());
            assertEquals(1L, jdbc.queryForObject(
                    "SELECT count(*) FROM orders WHERE client_id = ? AND idempotency_key = ?",
                    Long.class, IdConverter.toLong(client), key));
            assertEquals(1L, jdbc.queryForObject(
                    "SELECT count(*) FROM order_items WHERE order_id = ?", Long.class, orderId));
            assertEquals(1L, jdbc.queryForObject(
                    "SELECT count(*) FROM payments WHERE order_id = ?", Long.class, orderId));
            verify(gateway, times(1)).createSession(any(), any(), anyString());
            verifyNoInteractions(delivery, events);
        }
    }
}
