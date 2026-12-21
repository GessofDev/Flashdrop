package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationType;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.RefundReason;
import cl.flashdrop.orders.domain.model.RefundStatus;
import cl.flashdrop.orders.domain.model.RefundType;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentGatewayPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QA del comercio: D-26 (vence la aceptacion de la tienda) y D-28 (devolucion total). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StoreTimeoutAndRefundTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-30T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
    private static final UUID ORDER_ID = UUID.randomUUID();

    @Mock private OrderRepositoryPort orderRepository;
    @Mock private PaymentRepositoryPort paymentRepository;
    @Mock private RefundRepositoryPort refundRepository;
    @Mock private DeliveryOperationRepositoryPort deliveryOperations;
    @Mock private PaymentGatewayPort gateway;
    @Mock private DeliveryPort deliveryPort;
    @Mock private EventPublisherPort eventPublisher;
    @Mock private OrderStatusHistoryPort statusHistory;

    // ------------------------------------------------------------------ D-26

    private static Order newOrder() {
        return Order.builder().id(ORDER_ID).status(OrderStatus.NUEVO_PEDIDO).build();
    }

    private UnattendedOrderCanceller canceller() {
        UnattendedOrderCanceller canceller =
                new UnattendedOrderCanceller(orderRepository, deliveryPort, eventPublisher, CLOCK, statusHistory);
        ReflectionTestUtils.setField(canceller, "statusUpdatedRoutingKey", "order.status.updated");
        return canceller;
    }

    @Test
    void elPedidoSinAceptarSeCancelaYCierraSuRuta() {
        when(orderRepository.cancelStoreTimeout(ORDER_ID, OrderStatus.NUEVO_PEDIDO,
                CancellationReason.NO_STORE_RESPONSE, NOW)).thenReturn(true);

        canceller().cancel(newOrder(), CancellationReason.NO_STORE_RESPONSE);

        verify(deliveryPort).closeRoute(ORDER_ID, "Cancelado");
        verify(orderRepository, never()).cancelUnattended(any(), any(), any(), any());
    }

    @Test
    void siLaTiendaAceptoJustoAntesNoSeTocaNada() {
        when(orderRepository.cancelStoreTimeout(any(), any(), any(), any())).thenReturn(false);

        assertFalse(canceller().cancel(newOrder(), CancellationReason.NO_STORE_RESPONSE));

        verify(deliveryPort, never()).closeRoute(any(), any());
    }

    @Test
    void elVencimientoDeAceptacionSePuedeApagar() {
        UnattendedOrderCanceller canceller = mock(UnattendedOrderCanceller.class);
        UnattendedOrderTimeoutJobs jobs = new UnattendedOrderTimeoutJobs(orderRepository, canceller, CLOCK);
        when(orderRepository.findStoreResponseOverdue(NOW, UnattendedOrderTimeoutJobs.BATCH_SIZE))
                .thenReturn(List.of(newOrder()));

        ReflectionTestUtils.setField(jobs, "storeResponseEnabled", false);
        jobs.cancelStoreResponseTimeouts();
        verify(canceller, never()).cancel(any(), any());

        ReflectionTestUtils.setField(jobs, "storeResponseEnabled", true);
        jobs.cancelStoreResponseTimeouts();
        verify(canceller).cancel(any(), org.mockito.ArgumentMatchers.eq(CancellationReason.NO_STORE_RESPONSE));
    }

    // ------------------------------------------------------------------ D-28

    private RefundService refunds() {
        return new RefundService(paymentRepository, refundRepository, orderRepository, deliveryOperations, gateway,
                CLOCK);
    }

    private static Payment approvedPayment() {
        Payment payment = Payment.builder().id(7L).orderId(ORDER_ID).provider("FAKE").providerTxId("tx-7")
                .amount(new BigDecimal("13490")).createdAt(NOW).build();
        payment.approve("APPROVED", NOW);
        return payment;
    }

    private void closedOrder(OrderStatus status, String cancelReason) {
        when(paymentRepository.findRefundDue(anyInt())).thenReturn(List.of(approvedPayment()));
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(
                Order.builder().id(ORDER_ID).status(status).cancelReason(cancelReason).build()));
        when(refundRepository.sumCommittedByPaymentId(7L)).thenReturn(BigDecimal.ZERO);
        when(deliveryOperations.findByOrderId(ORDER_ID)).thenReturn(List.of());
    }

    @ParameterizedTest
    @CsvSource({
            "RECHAZADO,,RECHAZO",
            "CANCELADO,,CANCELACION",
            "CANCELADO,NO_STORE_RESPONSE,VENCIMIENTO",
            "CANCELADO,NO_COURIER,VENCIMIENTO"
    })
    void registraLaDevolucionTotalConSuMotivo(OrderStatus status, String cancelReason, RefundReason expected) {
        closedOrder(status, cancelReason);

        refunds().openDue();

        ArgumentCaptor<Refund> saved = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).save(saved.capture());
        assertEquals(RefundType.TOTAL, saved.getValue().getType());
        assertEquals(0, new BigDecimal("13490").compareTo(saved.getValue().getAmount()));
        assertEquals(expected, saved.getValue().getReason());
        assertEquals(RefundStatus.PENDIENTE, saved.getValue().getStatus());
        assertEquals("refund-p7", saved.getValue().getRefundKey());
    }

    @Test
    void anuladoDespuesDelRetiroQuedaComoF17() {
        closedOrder(OrderStatus.CANCELADO, null);
        UUID courier = UUID.randomUUID();
        when(deliveryOperations.findByOrderId(ORDER_ID)).thenReturn(List.of(DeliveryOperation.pending(
                ORDER_ID, DeliveryOperationType.CANCEL_AFTER_PICKUP, UUID.randomUUID(),
                cl.flashdrop.orders.domain.model.Role.REPARTIDOR, "Prueba", OrderStatus.CANCELADO, courier,
                OrderStatus.RETIRADO, "c-1", NOW).succeed(courier, OrderStatus.CANCELADO, NOW)));

        refunds().openDue();

        ArgumentCaptor<Refund> saved = ArgumentCaptor.forClass(Refund.class);
        verify(refundRepository).save(saved.capture());
        assertEquals(RefundReason.F17, saved.getValue().getReason());
    }

    @Test
    void noDevuelveDosVeces() {
        closedOrder(OrderStatus.RECHAZADO, null);
        when(refundRepository.sumCommittedByPaymentId(7L)).thenReturn(new BigDecimal("13490"));

        refunds().openDue();

        verify(refundRepository, never()).save(any());
    }

    private Refund pendingRefund() {
        return Refund.open(approvedPayment(), RefundType.TOTAL, new BigDecimal("13490"), RefundReason.RECHAZO,
                BigDecimal.ZERO, "refund-p7", NOW);
    }

    @Test
    void pideLaDevolucionALaPasarelaYLaMarcaHecha() {
        Refund refund = pendingRefund();
        when(refundRepository.findRetryDue(NOW, 5, RefundService.BATCH_SIZE)).thenReturn(List.of(refund));
        when(paymentRepository.findById(7L)).thenReturn(Optional.of(approvedPayment()));
        when(gateway.refund("tx-7", new BigDecimal("13490"), "refund-p7")).thenReturn("r-1");

        refunds().processDue();

        assertEquals(RefundStatus.HECHO, refund.getStatus());
        verify(refundRepository).save(refund);
    }

    @Test
    void siLaPasarelaFallaQuedaParaReintento() {
        Refund refund = pendingRefund();
        when(refundRepository.findRetryDue(NOW, 5, RefundService.BATCH_SIZE)).thenReturn(List.of(refund));
        when(paymentRepository.findById(7L)).thenReturn(Optional.of(approvedPayment()));
        when(gateway.refund(any(), any(), any())).thenThrow(new IllegalStateException("pasarela caida"));

        refunds().processDue();

        assertEquals(RefundStatus.FALLIDO, refund.getStatus());
        assertEquals(1, refund.getAttempts());
        assertEquals(NOW.plusMinutes(5), refund.getNextAttemptAt());
    }

    @Test
    void conLasDevolucionesApagadasNoHaceNada() {
        RefundService service = refunds();
        ReflectionTestUtils.setField(service, "enabled", false);

        service.run();

        verify(paymentRepository, never()).findRefundDue(anyInt());
    }
}
