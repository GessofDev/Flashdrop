package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.application.service.OrderPolicyResolver;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F1: motivo con el que la tienda rechaza un pedido. QA del comercio, D-16. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RejectionReasonUseCaseTest {

    @Mock private OrderRepositoryPort orderRepository;
    @Mock private DeliveryPort deliveryPort;
    @Mock private EventPublisherPort eventPublisher;
    @Mock private OrderStatusHistoryPort statusHistory;
    @Mock private CatalogPort catalogPort;
    @Mock private ClientPort clientPort;
    @Mock private OrderPolicyResolver policyResolver;

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-30T12:00:00Z");
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID RESTAURANT_ID = UUID.randomUUID();
    private static final Set<Role> TIENDA = Set.of(Role.RESTAURANTE);

    private UpdateOrderStatusUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new UpdateOrderStatusUseCase(orderRepository, deliveryPort, eventPublisher, catalogPort, clientPort,
                policyResolver, Clock.fixed(NOW.toInstant(), ZoneOffset.UTC), statusHistory);
        ReflectionTestUtils.setField(useCase, "statusUpdatedRoutingKey", "order.status.updated");
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(Order.builder()
                .id(ORDER_ID).clientId(UUID.randomUUID()).restaurantId(RESTAURANT_ID)
                .status(OrderStatus.NUEVO_PEDIDO).receptionMode(ReceptionMode.NORMAL).build()));
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        when(orderRepository.updateStatusIfCurrent(any(), any(), any())).thenReturn(true);
        when(orderRepository.acceptByStore(any(), any(), any(), any(), any())).thenReturn(true);
    }

    private void rechazar(String code, String text) {
        useCase.execute(ORDER_ID, "Rechazado", TIENDA, USER_ID, code, text);
    }

    @Test
    void guardaElMotivoElegido() {
        rechazar("SIN_STOCK", null);

        verify(orderRepository).recordRejectionReason(ORDER_ID, CancellationReason.SIN_STOCK, null, NOW);
        verify(deliveryPort).closeRoute(ORDER_ID, "Rechazado");
    }

    @Test
    void enOtroGuardaElTextoSinEspaciosSobrantes() {
        rechazar("OTRO", "  Se quemo el horno ");

        verify(orderRepository).recordRejectionReason(ORDER_ID, CancellationReason.OTRO, "Se quemo el horno", NOW);
    }

    /** Las APK instaladas rechazan sin motivo: deben seguir funcionando. */
    @Test
    void sinMotivoSigueRechazandoComoAntes() {
        useCase.execute(ORDER_ID, "Rechazado", TIENDA, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.RECHAZADO);
        verify(orderRepository, never()).recordRejectionReason(any(), any(), any(), any());
    }

    /** NO_COURIER lo pone el sistema: la tienda no puede usarlo. */
    @ParameterizedTest
    @ValueSource(strings = {"NO_COURIER", "CUALQUIERA"})
    void rechazaUnMotivoQueLaTiendaNoPuedeUsar(String code) {
        assertThrows(OrderDomainException.class, () -> rechazar(code, null));

        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
        verify(deliveryPort, never()).closeRoute(any(), any());
    }

    @Test
    void otroSinDetalleNoCambiaNada() {
        assertThrows(OrderDomainException.class, () -> rechazar("OTRO", "   "));

        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
    }

    @Test
    void enOtrosCambiosDeEstadoElMotivoSeIgnora() {
        useCase.execute(ORDER_ID, "Preparando", TIENDA, USER_ID, "CUALQUIERA", null);

        verify(orderRepository, never()).recordRejectionReason(any(), any(), any(), any());
    }
}
