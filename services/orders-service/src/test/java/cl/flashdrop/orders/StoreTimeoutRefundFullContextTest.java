package cl.flashdrop.orders;

import cl.flashdrop.orders.application.service.OrderPolicyResolver;
import cl.flashdrop.orders.application.service.RefundService;
import cl.flashdrop.orders.application.service.UnattendedOrderTimeoutJobs;
import cl.flashdrop.orders.application.usecase.GetOrderPaymentUseCase;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.RefundReason;
import cl.flashdrop.orders.domain.model.RefundStatus;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.AdminOrderPolicyController;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

/**
 * D-26 y D-28 de punta a punta contra PostgreSQL real: vence el plazo de la tienda, se cancela el pedido, se cierra la
 * ruta y se devuelve el pago completo una sola vez. Solo Delivery esta simulado.
 */
@SpringBootTest(properties = {
        "orders.payment.webhook-secret=refund-test-secret",
        "internal.api.key=test-internal-key",
        "flashdrop.orders.timeouts.courier-wait-delay-ms=3600000",
        "flashdrop.orders.timeouts.store-response-delay-ms=3600000",
        "orders.refunds.delay-ms=3600000",
        "flashdrop.orders.recovery.pending-operations-delay-ms=3600000"
})
class StoreTimeoutRefundFullContextTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:15-alpine"))
                    .withDatabaseName("orders_refunds").withUsername("orders_app").withPassword("orders_app_pass");

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private OrderRepositoryPort orders;
    @Autowired private PaymentRepositoryPort payments;
    @Autowired private RefundRepositoryPort refunds;
    @Autowired private UnattendedOrderTimeoutJobs timeoutJobs;
    @Autowired private RefundService refundService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private GetOrderPaymentUseCase paymentView;
    @Autowired private AdminOrderPolicyController adminPolicy;
    @Autowired private OrderPolicyResolver policies;
    @MockBean private DeliveryPort deliveryPort;

    private Order paidOrder(OffsetDateTime storeDueAt) {
        UUID clientId = IdConverter.toUuid(jdbc.queryForObject(
                "INSERT INTO client(user_id, created_at) VALUES (?, now()) RETURNING id", Long.class,
                System.nanoTime()));
        Order order = orders.save(Order.builder()
                .clientId(clientId)
                .restaurantId(IdConverter.toUuid(7L))
                .status(OrderStatus.NUEVO_PEDIDO)
                .address("Av. Providencia 1200")
                .subtotal(new BigDecimal("10990"))
                .deliveryFee(new BigDecimal("2500"))
                .total(new BigDecimal("13490"))
                .paymentMethod(PaymentMethod.TARJETA)
                .items(List.of())
                .build());
        orders.startStoreResponseWindow(order.getId(), storeDueAt);
        Payment payment = Payment.open(order.getId(), "FAKE", "tx-" + System.nanoTime(), new BigDecimal("13490"),
                OffsetDateTime.now());
        payment.approve("APPROVED", OffsetDateTime.now());
        payments.save(payment);
        return order;
    }

    private OrderStatus statusOf(Order order) {
        return orders.findById(order.getId()).orElseThrow().getStatus();
    }

    @Test
    void vencidoElPlazo_seCancela_cierraRuta_yDevuelveTodoUnaSolaVez() {
        Order overdue = paidOrder(OffsetDateTime.now().minusMinutes(1));
        Order onTime = paidOrder(OffsetDateTime.now().plusMinutes(10));

        timeoutJobs.cancelStoreResponseTimeouts();

        assertEquals(OrderStatus.CANCELADO, statusOf(overdue));
        assertEquals("NO_STORE_RESPONSE", orders.findById(overdue.getId()).orElseThrow().getCancelReason());
        assertEquals(OrderStatus.NUEVO_PEDIDO, statusOf(onTime));
        verify(deliveryPort).closeRoute(overdue.getId(), "Cancelado");

        refundService.run();
        refundService.run();

        List<Refund> done = refunds.findByOrderId(overdue.getId());
        assertEquals(1, done.size());
        assertEquals(RefundStatus.HECHO, done.get(0).getStatus());
        assertEquals(RefundReason.VENCIMIENTO, done.get(0).getReason());
        assertEquals(0, new BigDecimal("13490").compareTo(done.get(0).getAmount()));
        assertEquals(0, refunds.findByOrderId(onTime.getId()).size());
    }

    @Test
    void laApiDelPagoInformaLaDevolucion() {
        Order order = paidOrder(OffsetDateTime.now().minusMinutes(1));
        long userId = jdbc.queryForObject("SELECT user_id FROM client WHERE id = ?", Long.class,
                IdConverter.toLong(order.getClientId()));
        assertEquals(null, paymentView.execute(order.getId(), IdConverter.toUuid(userId)).refundStatus());

        timeoutJobs.cancelStoreResponseTimeouts();
        refundService.run();

        GetOrderPaymentUseCase.PaymentView view = paymentView.execute(order.getId(), IdConverter.toUuid(userId));
        assertEquals("APROBADO", view.paymentStatus());
        assertEquals("HECHO", view.refundStatus());
    }

    /** El plazo de aceptacion es un parametro del administrador; sin enviarlo se conserva. */
    @Test
    void elAdministradorCambiaElPlazoDeAceptacion() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("1", null,
                List.of(new SimpleGrantedAuthority("ROLE_Cliente"),
                        new SimpleGrantedAuthority("ROLE_Restaurante"), new SimpleGrantedAuthority("ROLE_Repartidor"))));
        try {
            adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 20, 3));
            assertEquals(3, policies.effectiveFor(null).storeResponseMinutes());

            adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 20, null));
            assertEquals(3, policies.effectiveFor(null).storeResponseMinutes());
        } finally {
            adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 20, 10));
            SecurityContextHolder.clearContext();
        }
    }

    /** Los pagos de pedidos ya cerrados antes de esta funcion quedan fuera (migracion V16). */
    @Test
    void unPagoExcluidoNoSeDevuelveSolo() {
        Order rejected = paidOrder(OffsetDateTime.now().plusMinutes(10));
        orders.updateStatus(rejected.getId(), OrderStatus.RECHAZADO);
        jdbc.update("UPDATE payments SET auto_refund = false WHERE order_id = ?",
                IdConverter.toLong(rejected.getId()));

        refundService.run();

        assertEquals(0, refunds.findByOrderId(rejected.getId()).size());
    }
}
