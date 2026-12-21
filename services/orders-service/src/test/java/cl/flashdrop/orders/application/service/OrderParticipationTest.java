package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.model.DeliveryOperationType;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderParticipationTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-10T12:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID STORE = UUID.randomUUID();
    private static final UUID COURIER = UUID.randomUUID();

    private final ClientPort clients = mock(ClientPort.class);
    private final CatalogPort catalog = mock(CatalogPort.class);
    private final DeliveryPort delivery = mock(DeliveryPort.class);
    private final DeliveryOperationRepositoryPort operations = mock(DeliveryOperationRepositoryPort.class);
    private final OrderParticipation participation = new OrderParticipation(clients, catalog, delivery, operations,
            Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC));

    private Order order(OrderStatus status, UUID deliveryId) {
        return Order.builder().id(UUID.randomUUID()).clientId(CLIENT).restaurantId(STORE).deliveryId(deliveryId)
                .status(status).build();
    }

    private DeliveryOperation released(Order order, OffsetDateTime at) {
        return new DeliveryOperation(1L, order.getId(), DeliveryOperationType.RELEASE, DeliveryOperationState.SUCCEEDED,
                USER, Role.REPARTIDOR, "Pinchadura", null, COURIER, null, OrderStatus.LISTO_PARA_RETIRO,
                OrderStatus.LISTO_PARA_RETIRO, "c1", null, at, at, null, null);
    }

    @Test
    void cliente_soloSiEsElDueno() {
        when(clients.findClientIdByUserId(USER)).thenReturn(Optional.of(CLIENT));
        assertTrue(participation.participates(order(OrderStatus.PREPARANDO, null), USER, Role.CLIENTE));
        when(clients.findClientIdByUserId(USER)).thenReturn(Optional.of(UUID.randomUUID()));
        assertFalse(participation.participates(order(OrderStatus.PREPARANDO, null), USER, Role.CLIENTE));
    }

    @Test
    void local_noVePedidosSinPagar() {
        when(catalog.checkRestaurantMembership(USER, STORE)).thenReturn(true);
        assertTrue(participation.participates(order(OrderStatus.PREPARANDO, null), USER, Role.RESTAURANTE));
        assertFalse(participation.participates(order(OrderStatus.PENDIENTE_PAGO, null), USER, Role.RESTAURANTE));
    }

    @Test
    void repartidor_asignado_oQueLoSoltoHaceMenosDe24h() {
        when(delivery.findDeliveryIdByUserId(USER)).thenReturn(Optional.of(COURIER));
        assertTrue(participation.participates(order(OrderStatus.RETIRADO, COURIER), USER, Role.REPARTIDOR));

        Order free = order(OrderStatus.LISTO_PARA_RETIRO, null);
        when(operations.findByOrderId(free.getId())).thenReturn(List.of(released(free, NOW.minusHours(2))));
        assertTrue(participation.participates(free, USER, Role.REPARTIDOR));

        Order old = order(OrderStatus.LISTO_PARA_RETIRO, null);
        when(operations.findByOrderId(old.getId())).thenReturn(List.of(released(old, NOW.minusHours(30))));
        assertFalse(participation.participates(old, USER, Role.REPARTIDOR));
    }

    @Test
    void repartidor_queSoloLoVioEnDisponibles_noParticipa() {
        when(delivery.findDeliveryIdByUserId(USER)).thenReturn(Optional.of(COURIER));
        Order free = order(OrderStatus.LISTO_PARA_RETIRO, null);
        when(operations.findByOrderId(free.getId())).thenReturn(List.of());
        assertFalse(participation.participates(free, USER, Role.REPARTIDOR));
    }

    @Test
    void soporte_noParticipa() {
        assertFalse(participation.participates(order(OrderStatus.PREPARANDO, null), USER, Role.SOPORTE));
    }
}
