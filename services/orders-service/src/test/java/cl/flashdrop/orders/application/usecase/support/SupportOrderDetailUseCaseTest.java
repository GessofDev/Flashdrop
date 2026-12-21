package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.application.OrderEnricher;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportOrderDetailUseCaseTest {

    private static final UUID ID = UUID.randomUUID();

    @Mock private OrderRepositoryPort orders;
    @Mock private OrderEnricher enricher;
    @Mock private DeliveryOperationRepositoryPort deliveryOperations;
    @Mock private RefundRepositoryPort refunds;
    @Mock private OrderStatusHistoryPort statusHistory;

    private SupportOrderDetailUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new SupportOrderDetailUseCase(orders, enricher, deliveryOperations, refunds, statusHistory);
    }

    @Test
    void incluyeElHistorialDeEstadosYNuncaElCodigoDeEntrega() {
        Order order = Order.builder().id(ID).status(OrderStatus.ENTREGADO).deliveryCode("123456").build();
        List<StatusChange> history = List.of(new StatusChange(null, OrderStatus.PENDIENTE_PAGO,
                StatusActor.CLIENTE, OffsetDateTime.parse("2026-12-11T15:00:00Z")));
        when(orders.findById(ID)).thenReturn(Optional.of(order));
        when(deliveryOperations.findByOrderId(ID)).thenReturn(List.of());
        when(refunds.findByOrderId(ID)).thenReturn(List.of());
        when(statusHistory.findByOrderId(ID)).thenReturn(history);

        SupportOrderDetailUseCase.Detail detail = useCase.execute(ID);

        assertEquals(history, detail.statusHistory());
        assertNull(detail.order().getDeliveryCode());
    }

    @Test
    void siCatalogOAuthNoRespondenIgualDevuelveElPedidoSinNombreDeCliente() {
        Order order = Order.builder().id(ID).status(OrderStatus.PREPARANDO).build();
        when(orders.findById(ID)).thenReturn(Optional.of(order));
        doThrow(new IllegalStateException("auth caido")).when(enricher).enrich(any());
        when(deliveryOperations.findByOrderId(ID)).thenReturn(List.of());
        when(refunds.findByOrderId(ID)).thenReturn(List.of());
        when(statusHistory.findByOrderId(ID)).thenReturn(List.of());

        SupportOrderDetailUseCase.Detail detail = useCase.execute(ID);

        assertSame(order, detail.order());
        assertNull(detail.order().getClientInfo());
        assertEquals(List.of(), detail.statusHistory(), "un pedido anterior al historial llega sin filas");
    }

    @Test
    void pedidoInexistente_da404() {
        when(orders.findById(ID)).thenReturn(Optional.empty());

        assertThrows(TicketNotFoundException.class, () -> useCase.execute(ID));
    }
}
