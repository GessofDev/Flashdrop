package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.PaymentStatus;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Vencimiento de los pedidos que el cliente no pago a tiempo. */
@ExtendWith(MockitoExtension.class)
class PaymentExpirationTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-11T12:00:00Z");

    @Mock private OrderRepositoryPort orderRepository;
    @Mock private PaymentRepositoryPort paymentRepository;
    @Mock private EventPublisherPort eventPublisher;
    @Mock private OrderStatusHistoryPort statusHistory;

    private PaymentExpirationService service;
    private PaymentExpirationJob job;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        service = new PaymentExpirationService(orderRepository, paymentRepository, eventPublisher, clock, statusHistory);
        ReflectionTestUtils.setField(service, "statusUpdatedRoutingKey", "order.status.updated");
        job = new PaymentExpirationJob(orderRepository, service, clock);
    }

    private static Order unpaid() {
        return Order.builder().id(UUID.randomUUID()).status(OrderStatus.PENDIENTE_PAGO).build();
    }

    @Test
    void expire_pedidoSinPagar_loCancelaConSuMotivoYVenceSuPago() {
        Order order = unpaid();
        Payment open = Payment.open(order.getId(), "FAKE", "tx-1", BigDecimal.TEN, NOW.minusMinutes(16));
        when(orderRepository.cancelUnattended(order.getId(), OrderStatus.PENDIENTE_PAGO,
                CancellationReason.PAGO_VENCIDO, NOW)).thenReturn(true);
        when(paymentRepository.findByOrderId(order.getId())).thenReturn(List.of(open));

        assertTrue(service.expire(order));

        assertEquals(PaymentStatus.EXPIRADO, open.getStatus());
        verify(paymentRepository).save(open);
        verify(eventPublisher).publish(eq("order.status.updated"), any());
        verify(statusHistory).record(order.getId(), OrderStatus.PENDIENTE_PAGO, OrderStatus.CANCELADO,
                StatusActor.SISTEMA, NOW);
    }

    @Test
    void expire_siElPedidoYaSePago_noHaceNada() {
        Order order = unpaid();
        when(orderRepository.cancelUnattended(any(), any(), any(), any())).thenReturn(false);

        assertFalse(service.expire(order));

        verifyNoInteractions(paymentRepository, eventPublisher, statusHistory);
    }

    @Test
    void expire_noTocaLosPagosYaResueltos() {
        Order order = unpaid();
        Payment approved = Payment.open(order.getId(), "FAKE", "tx-2", BigDecimal.TEN, NOW.minusMinutes(20));
        approved.approve("APPROVED", NOW.minusMinutes(19));
        when(orderRepository.cancelUnattended(any(), any(), any(), any())).thenReturn(true);
        when(paymentRepository.findByOrderId(order.getId())).thenReturn(List.of(approved));

        service.expire(order);

        verify(paymentRepository, never()).save(any());
    }

    @Test
    void run_unFalloNoFrenaALosDemasPedidos() {
        Order failing = unpaid();
        Order fine = unpaid();
        when(orderRepository.cancelUnattended(eq(failing.getId()), any(), any(), any()))
                .thenThrow(new IllegalStateException("base caida"));
        when(orderRepository.cancelUnattended(eq(fine.getId()), any(), any(), any())).thenReturn(true);
        when(paymentRepository.findByOrderId(fine.getId())).thenReturn(List.of());

        assertEquals(1, job.run(List.of(failing, fine)));
    }

    @Test
    void expireUnpaidOrders_pideSoloLosVencidosALaHoraActual() {
        when(orderRepository.findPaymentOverdue(NOW, PaymentExpirationJob.BATCH_SIZE)).thenReturn(List.of());

        job.expireUnpaidOrders();

        verify(orderRepository).findPaymentOverdue(NOW, PaymentExpirationJob.BATCH_SIZE);
    }

    @Test
    void expireUnpaidOrders_apagadoPorConfiguracion_noConsulta() {
        ReflectionTestUtils.setField(job, "enabled", false);

        job.expireUnpaidOrders();

        verifyNoInteractions(orderRepository);
    }
}
