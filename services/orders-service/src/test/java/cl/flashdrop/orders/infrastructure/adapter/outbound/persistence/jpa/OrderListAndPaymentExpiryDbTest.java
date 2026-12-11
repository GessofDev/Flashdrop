package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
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
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Consultas nuevas de la lista de pedidos y del vencimiento de pagos, contra PostgreSQL real con las
 * migraciones reales (incluida V17).
 */
class OrderListAndPaymentExpiryDbTest extends PostgresIntegrationTestSupport {

    @Autowired private SpringDataOrderRepository orderRepository;
    @Autowired private SpringDataOrderItemRepository orderItemRepository;
    @Autowired private SpringDataOrderDeliveryCodeAttemptRepository attemptRepository;
    @Autowired private SpringDataClientRepository clientRepository;

    private JpaOrderRepositoryAdapter orders;
    private UUID clientId;
    private UUID restaurantId;
    private final OffsetDateTime now = OffsetDateTime.now().withNano(0);

    @BeforeEach
    void setUp() {
        orders = new JpaOrderRepositoryAdapter(orderRepository, orderItemRepository, attemptRepository);
        ClientEntity client = clientRepository.save(ClientEntity.builder()
                .userId(System.nanoTime()).createdAt(OffsetDateTime.now()).build());
        clientId = IdConverter.toUuid(client.getId());
        // Un local propio por prueba: la base se comparte entre las pruebas de la clase.
        restaurantId = IdConverter.toUuid(100_000L + (System.nanoTime() % 100_000L));
    }

    private Order order(OrderStatus status, OffsetDateTime paymentExpiresAt) {
        try {
            Thread.sleep(15); // created_at distinto en cada pedido
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return orders.save(Order.builder().clientId(clientId).restaurantId(restaurantId)
                .status(status).address("Calle 1").paymentExpiresAt(paymentExpiresAt)
                .subtotal(BigDecimal.valueOf(7500)).deliveryFee(BigDecimal.valueOf(2500)).total(BigDecimal.valueOf(10000))
                .paymentMethod(PaymentMethod.TARJETA).items(List.of()).build());
    }

    private List<UUID> ids(List<Order> list) {
        return list.stream().map(Order::getId).toList();
    }

    @Test
    void findVisibleToStore_conEstados_devuelveSoloEsosDelMasNuevoAlMasAntiguo() {
        Order first = order(OrderStatus.NUEVO_PEDIDO, null);
        order(OrderStatus.ENTREGADO, null);
        Order second = order(OrderStatus.PREPARANDO, null);
        order(OrderStatus.CANCELADO, null);

        List<Order> active = orders.findVisibleToStore(restaurantId,
                Set.of(OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO));

        assertEquals(List.of(second.getId(), first.getId()), ids(active));
    }

    @Test
    void findVisibleToStore_pidiendoPendienteDePago_nuncaLoDevuelve() {
        order(OrderStatus.PENDIENTE_PAGO, now.plusMinutes(10));

        assertTrue(orders.findVisibleToStore(restaurantId, Set.of(OrderStatus.PENDIENTE_PAGO)).isEmpty());
    }

    @Test
    void findVisibleToStore_sinEstados_vieneOrdenadoYSinLosSinPagar() {
        Order old = order(OrderStatus.ENTREGADO, null);
        order(OrderStatus.PENDIENTE_PAGO, now.plusMinutes(10));
        Order recent = order(OrderStatus.NUEVO_PEDIDO, null);

        assertEquals(List.of(recent.getId(), old.getId()), ids(orders.findVisibleToStore(restaurantId)));
    }

    @Test
    void findByClientId_vieneDelMasNuevoAlMasAntiguo() {
        Order a = order(OrderStatus.ENTREGADO, null);
        Order b = order(OrderStatus.CANCELADO, null);
        Order c = order(OrderStatus.NUEVO_PEDIDO, null);

        assertEquals(List.of(c.getId(), b.getId(), a.getId()), ids(orders.findByClientId(clientId)));
    }

    @Test
    void findPaymentOverdue_soloPendientesDePagoConElPlazoVencido() {
        Order overdue = order(OrderStatus.PENDIENTE_PAGO, now.minusMinutes(1));
        Order onTime = order(OrderStatus.PENDIENTE_PAGO, now.plusMinutes(5));
        Order paid = order(OrderStatus.NUEVO_PEDIDO, now.minusMinutes(30));

        List<UUID> found = ids(orders.findPaymentOverdue(now, 100));

        assertTrue(found.contains(overdue.getId()));
        assertFalse(found.contains(onTime.getId()));
        assertFalse(found.contains(paid.getId()));
    }

    @Test
    void cancelUnattended_pagoVencido_dejaCanceladoConMotivoYFecha() {
        Order overdue = order(OrderStatus.PENDIENTE_PAGO, now.minusMinutes(1));

        assertTrue(orders.cancelUnattended(overdue.getId(), OrderStatus.PENDIENTE_PAGO,
                CancellationReason.PAGO_VENCIDO, now));

        Order loaded = orders.findById(overdue.getId()).orElseThrow();
        assertEquals(OrderStatus.CANCELADO, loaded.getStatus());
        assertEquals("PAGO_VENCIDO", loaded.getCancelReason());
        assertEquals(now.toInstant(), loaded.getCancelledAt().toInstant());
        // Si el pedido ya no esta pendiente de pago (se pago justo antes), no se vuelve a tocar.
        assertFalse(orders.cancelUnattended(overdue.getId(), OrderStatus.PENDIENTE_PAGO,
                CancellationReason.PAGO_VENCIDO, now));
    }

    @Test
    void save_motivoDeAnulacionDe500Caracteres_seGuardaCompleto() {
        Order picked = order(OrderStatus.RETIRADO, null);
        String longReason = "x".repeat(500);
        picked.setStatus(OrderStatus.CANCELADO);
        picked.setCancelReason(CancellationReason.ANULADO_TRAS_RETIRO.name());
        picked.setCancelReasonText(longReason);
        picked.setCancelledAt(now);
        orders.save(picked);

        Order loaded = orders.findById(picked.getId()).orElseThrow();

        assertEquals(longReason, loaded.getCancelReasonText());
        assertEquals("ANULADO_TRAS_RETIRO", loaded.getCancelReason());
    }

    @Test
    void recordCancellationReason_codigosAgotados_guardaMotivoYFecha() {
        Order locked = order(OrderStatus.RETIRADO, null);
        orders.updateStatus(locked.getId(), OrderStatus.CANCELADO);

        orders.recordCancellationReason(locked.getId(), CancellationReason.CODIGO_AGOTADO, null, now);

        Order loaded = orders.findById(locked.getId()).orElseThrow();
        assertEquals(OrderStatus.CANCELADO, loaded.getStatus());
        assertEquals("CODIGO_AGOTADO", loaded.getCancelReason());
        assertEquals(now.toInstant(), loaded.getCancelledAt().toInstant());
    }
}
