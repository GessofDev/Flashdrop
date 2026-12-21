package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.DeliveryRoute;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.domain.model.PaymentStatus;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ConfirmPaymentUseCaseTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-19T12:00:00Z");

    @Mock private PaymentRepositoryPort paymentRepository;
    @Mock private OrderRepositoryPort orderRepository;
    @Mock private CatalogPort catalogPort;
    @Mock private ClientPort clientPort;
    @Mock private DeliveryPort deliveryPort;
    @Mock private EventPublisherPort eventPublisher;
    @Mock private OrderStatusHistoryPort statusHistory;
    @Mock private cl.flashdrop.orders.application.service.OrderPolicyResolver policyResolver;

    private ConfirmPaymentUseCase useCase;

    private final UUID orderId = UUID.randomUUID();
    private final UUID restaurantId = UUID.randomUUID();
    private final UUID clientId = UUID.randomUUID();
    private final UUID clientUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        useCase = new ConfirmPaymentUseCase(paymentRepository, orderRepository, catalogPort, clientPort,
                deliveryPort, eventPublisher, Clock.fixed(NOW.toInstant(), ZoneOffset.UTC), policyResolver, statusHistory);
        lenient().when(policyResolver.effectiveFor(any()))
                .thenReturn(new cl.flashdrop.orders.domain.model.OrderPolicy.Effective(15, 10, 5, 20));
        ReflectionTestUtils.setField(useCase, "defaultDistanceKm", BigDecimal.valueOf(3.2));
        ReflectionTestUtils.setField(useCase, "defaultEstimatedMinutes", 20);
        ReflectionTestUtils.setField(useCase, "orderCreatedRoutingKey", "order.created");
    }

    private Payment pendingPayment() {
        return Payment.open(orderId, "FAKE", "tx-1", BigDecimal.valueOf(3500), NOW.minusMinutes(2));
    }

    private Order order(OrderStatus status) {
        return Order.builder().id(orderId).clientId(clientId).restaurantId(restaurantId).status(status)
                .address("Av. Providencia 1200").commune("Providencia").total(BigDecimal.valueOf(3500))
                .distanceKm(new BigDecimal("4.50")).estimatedMinutes(25)
                .paymentMethod(PaymentMethod.TARJETA).receptionMode(ReceptionMode.SEGURO).build();
    }

    private void stubFound(Payment payment, Order order) {
        when(paymentRepository.findByProviderAndProviderTxId("FAKE", "tx-1")).thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
    }

    @Test
    void pagoAprobado_dejaNuevoPedido_creaRutaYPublicaEventoSinAceptarPorLaTienda() {
        Payment payment = pendingPayment();
        stubFound(payment, order(OrderStatus.PENDIENTE_PAGO));
        when(orderRepository.confirmPayment(orderId)).thenReturn(true);
        when(catalogPort.findRestaurantById(restaurantId)).thenReturn(Optional.of(RestaurantInfo.builder()
                .restaurantId(restaurantId).merchantId(88L).name("Burgers House").address("Los Leones 300")
                .latitude(new BigDecimal("-33.4")).longitude(new BigDecimal("-70.6")).build()));
        when(clientPort.findUserIdByClientId(clientId)).thenReturn(Optional.of(clientUserId));

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", true, "APPROVED");

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_ACTIVATED, outcome);
        assertEquals(PaymentStatus.APROBADO, payment.getStatus());
        verify(paymentRepository).save(payment);
        // D-26: al activarse empieza el plazo de la tienda (10 minutos en la politica simulada).
        verify(orderRepository).startStoreResponseWindow(orderId, NOW.plusMinutes(10));
        ArgumentCaptor<DeliveryRoute> route = ArgumentCaptor.forClass(DeliveryRoute.class);
        verify(deliveryPort).saveRoute(route.capture());
        assertEquals(orderId, route.getValue().getOrderId());
        assertEquals("Burgers House, Los Leones 300", route.getValue().getPickupAddress());
        assertEquals(0, new BigDecimal("4.50").compareTo(route.getValue().getDistanceKm()));
        assertEquals(25, route.getValue().getEstimatedMinutes());
        assertEquals(clientUserId, route.getValue().getClientUserId());
        assertEquals(88L, route.getValue().getMerchantId());
        ArgumentCaptor<cl.flashdrop.orders.infrastructure.messaging.event.OrderCreatedEvent> event =
                ArgumentCaptor.forClass(cl.flashdrop.orders.infrastructure.messaging.event.OrderCreatedEvent.class);
        verify(eventPublisher).publish(eq("order.created"), event.capture());
        assertEquals("Nuevo pedido", event.getValue().getStatus());
        verify(orderRepository, never()).acceptByStore(any(), any(), any(), any(), any());
        verify(statusHistory).record(orderId, OrderStatus.PENDIENTE_PAGO, OrderStatus.NUEVO_PEDIDO, StatusActor.SISTEMA, NOW);
    }

    @Test
    void pagoRechazadoDejaElPedidoPendienteSinRutaNiEvento() {
        Payment payment = pendingPayment();
        stubFound(payment, order(OrderStatus.PENDIENTE_PAGO));

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", false, "REJECTED");

        assertEquals(ConfirmPaymentUseCase.Outcome.PAYMENT_REJECTED, outcome);
        assertEquals(PaymentStatus.RECHAZADO, payment.getStatus());
        verify(orderRepository, never()).confirmPayment(any());
        verifyNoInteractions(deliveryPort, eventPublisher, statusHistory);
    }

    @Test
    void elAvisoAprobadoRepetidoNoVuelveACrearLaRutaNiElEvento() {
        Payment payment = pendingPayment();
        payment.approve("APPROVED", NOW.minusMinutes(1));
        stubFound(payment, order(OrderStatus.NUEVO_PEDIDO));

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", true, "APPROVED");

        assertEquals(ConfirmPaymentUseCase.Outcome.ALREADY_CONFIRMED, outcome);
        verify(orderRepository, never()).confirmPayment(any());
        verifyNoInteractions(deliveryPort, eventPublisher, statusHistory);
    }

    @Test
    void pagoAprobadoDeUnPedidoCanceladoNoLoReactiva() {
        stubFound(pendingPayment(), order(OrderStatus.CANCELADO));

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", true, "APPROVED");

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_NOT_PENDING, outcome);
        verify(orderRepository, never()).confirmPayment(any());
        verifyNoInteractions(deliveryPort, eventPublisher);
    }

    @Test
    void siElPedidoDejoDeEstarPendienteEnMedioDeLaConfirmacionNoSeCreaLaRuta() {
        stubFound(pendingPayment(), order(OrderStatus.PENDIENTE_PAGO));
        when(orderRepository.confirmPayment(any())).thenReturn(false);

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_NOT_PENDING, useCase.execute("FAKE", "tx-1", true, "APPROVED"));
        verifyNoInteractions(deliveryPort, eventPublisher, statusHistory);
    }

    @Test
    void unPagoAprobadoNoPuedePasarARechazado() {
        Payment payment = pendingPayment();
        payment.approve("APPROVED", NOW);
        stubFound(payment, order(OrderStatus.NUEVO_PEDIDO));

        assertThrows(OrderDomainException.class, () -> useCase.execute("FAKE", "tx-1", false, "REJECTED"));
        assertEquals(PaymentStatus.APROBADO, payment.getStatus());
    }

    @Test
    void pagoInexistenteDa404() {
        when(paymentRepository.findByProviderAndProviderTxId("FAKE", "nope")).thenReturn(Optional.empty());

        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute("FAKE", "nope", true, "APPROVED"));
        assertTrue(ex.getMessage().toLowerCase().contains("no encontrado"));
    }

    @Test
    void aprobarFueraDePlazoExigiendoElPlazo_dejaElPagoVencidoYNoActivaElPedido() {
        Payment payment = pendingPayment();
        Order expired = order(OrderStatus.PENDIENTE_PAGO);
        expired.setPaymentExpiresAt(NOW.minusMinutes(4));
        stubFound(payment, expired);

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", true, "APPROVED", true);

        assertEquals(ConfirmPaymentUseCase.Outcome.PAYMENT_EXPIRED, outcome);
        assertEquals(PaymentStatus.EXPIRADO, payment.getStatus());
        verify(paymentRepository).save(payment);
        verify(orderRepository, never()).confirmPayment(any());
        verifyNoInteractions(deliveryPort, eventPublisher);
    }

    @Test
    void aprobarADentroDelPlazoExigiendoElPlazo_activaElPedidoComoSiempre() {
        Payment payment = pendingPayment();
        Order onTime = order(OrderStatus.PENDIENTE_PAGO);
        onTime.setPaymentExpiresAt(NOW.plusMinutes(5));
        stubFound(payment, onTime);
        when(orderRepository.confirmPayment(orderId)).thenReturn(true);
        when(catalogPort.findRestaurantById(restaurantId)).thenReturn(Optional.empty());
        when(clientPort.findUserIdByClientId(clientId)).thenReturn(Optional.empty());

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", true, "APPROVED", true);

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_ACTIVATED, outcome);
        assertEquals(PaymentStatus.APROBADO, payment.getStatus());
    }

    @Test
    void rechazarFueraDePlazoExigiendoElPlazo_siguePasandoComoRechazo() {
        Payment payment = pendingPayment();
        Order expired = order(OrderStatus.PENDIENTE_PAGO);
        expired.setPaymentExpiresAt(NOW.minusMinutes(4));
        stubFound(payment, expired);

        ConfirmPaymentUseCase.Outcome outcome = useCase.execute("FAKE", "tx-1", false, "REJECTED", true);

        assertEquals(ConfirmPaymentUseCase.Outcome.PAYMENT_REJECTED, outcome);
    }

    @Test
    void avisoDeUnaPasarelaRealFueraDePlazo_sinExigirElPlazo_noCambiaElComportamiento() {
        Payment payment = pendingPayment();
        Order expired = order(OrderStatus.PENDIENTE_PAGO);
        expired.setPaymentExpiresAt(NOW.minusMinutes(1));
        stubFound(payment, expired);
        when(orderRepository.confirmPayment(orderId)).thenReturn(true);
        when(catalogPort.findRestaurantById(restaurantId)).thenReturn(Optional.empty());
        when(clientPort.findUserIdByClientId(clientId)).thenReturn(Optional.empty());

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_ACTIVATED, useCase.execute("FAKE", "tx-1", true, "APPROVED"));
    }
}
