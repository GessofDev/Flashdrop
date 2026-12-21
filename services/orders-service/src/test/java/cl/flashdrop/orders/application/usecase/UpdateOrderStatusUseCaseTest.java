package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.exception.StatusTransitionForbiddenException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.messaging.event.OrderStatusUpdatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Cubre ORD-F8 (sin tests dedicados previamente) y PR-orders-status-authz (spec FR-4):
 * rol → estados que puede fijar (403), ownership del restaurante para el rol Restaurante
 * (403, IDOR — riesgo #15 del plan), asignación del pedido para el rol Repartidor (403,
 * acuerdo con delivery-service) y matriz de transición del dominio (409).
 */
@ExtendWith(MockitoExtension.class)
class UpdateOrderStatusUseCaseTest {

    @Mock
    private OrderRepositoryPort orderRepository;

    @Mock
    private DeliveryPort deliveryPort;

    @Mock
    private EventPublisherPort eventPublisher;

    @Mock
    private OrderStatusHistoryPort statusHistory;

    @Mock
    private CatalogPort catalogPort;

    @Mock
    private ClientPort clientPort;

    @Mock
    private cl.flashdrop.orders.application.service.OrderPolicyResolver policyResolver;

    private static final java.time.OffsetDateTime NOW = java.time.OffsetDateTime.parse("2026-11-19T12:00:00Z");

    private UpdateOrderStatusUseCase useCase;

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID RESTAURANT_ID = UUID.randomUUID();
    private static final UUID DELIVERY_ID = UUID.randomUUID();
    private static final UUID CLIENT_ID = UUID.randomUUID();

    private static final Set<Role> RESTAURANTE = Set.of(Role.RESTAURANTE);
    private static final Set<Role> REPARTIDOR = Set.of(Role.REPARTIDOR);

    @BeforeEach
    void setUp() {
        useCase = new UpdateOrderStatusUseCase(orderRepository, deliveryPort, eventPublisher, catalogPort, clientPort,
                policyResolver, java.time.Clock.fixed(NOW.toInstant(), java.time.ZoneOffset.UTC), statusHistory);
        org.mockito.Mockito.lenient().when(orderRepository.updateStatusIfCurrent(any(), any(), any())).thenReturn(true);
        org.mockito.Mockito.lenient().when(orderRepository.acceptByStore(any(), any(), any(), any(), any())).thenReturn(true);
        org.mockito.Mockito.lenient().when(orderRepository.markReadyForPickup(any(), any(), any(), any())).thenReturn(true);
        org.mockito.Mockito.lenient().when(policyResolver.effectiveFor(any()))
                .thenReturn(new cl.flashdrop.orders.domain.model.OrderPolicy.Effective(15, 10, 5, 20));
        ReflectionTestUtils.setField(useCase, "statusUpdatedRoutingKey", "order.status.updated");
    }

    private void givenOrderWithStatus(OrderStatus status) {
        givenOrder(status, DELIVERY_ID);
    }

    private void givenOrder(OrderStatus status, UUID assignedDeliveryId) {
        givenOrder(status, assignedDeliveryId, ReceptionMode.NORMAL);
    }

    private void givenOrder(OrderStatus status, UUID assignedDeliveryId, ReceptionMode mode) {
        Order order = Order.builder().id(ORDER_ID).clientId(CLIENT_ID).restaurantId(RESTAURANT_ID)
                .deliveryId(assignedDeliveryId).status(status).receptionMode(mode).build();
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private void givenUserIsDelivery(UUID deliveryId) {
        when(deliveryPort.findDeliveryIdByUserId(USER_ID)).thenReturn(Optional.ofNullable(deliveryId));
    }

    private void givenUserOwnsRestaurant(UUID restaurantId) {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID))
                .thenReturn(RESTAURANT_ID.equals(restaurantId));
    }

    private void assertNothingPersisted() {
        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
        verify(deliveryPort, never()).updateRouteStatusByOrder(any(), anyString());
        verify(eventPublisher, never()).publish(anyString(), any());
    }

    @Test
    void clientePropietario_puedeCancelarPedidoNuevo() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, null);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID);
        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.CANCELADO);
        verify(deliveryPort, never()).updateRouteStatusByOrder(any(), anyString());
        verify(statusHistory).record(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.CANCELADO, StatusActor.CLIENTE, NOW);
    }

    @Test
    void clienteAjeno_noPuedeCancelar() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, null);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(UUID.randomUUID()));
        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID));
        assertNothingPersisted();
    }

    /** La espera de repartidor cuenta desde que el pedido queda listo para retiro, no desde la cocina. */
    @Test
    void dejarElPedidoListoParaRetiroFijaLaEsperaDeRepartidor() {
        givenOrder(OrderStatus.PREPARANDO, null);
        givenUserOwnsRestaurant(RESTAURANT_ID);

        useCase.execute(ORDER_ID, "Listo para retiro", RESTAURANTE, USER_ID);

        verify(orderRepository).markReadyForPickup(ORDER_ID, OrderStatus.PREPARANDO, NOW, NOW.plusMinutes(20));
        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
        verify(statusHistory).record(ORDER_ID, OrderStatus.PREPARANDO, OrderStatus.LISTO_PARA_RETIRO,
                StatusActor.RESTAURANTE, NOW);
    }

    /** Si otro proceso cambio el estado antes, el cambio no se aplica y tampoco queda en el historial. */
    @Test
    void siElCambioNoSeAplica_noQuedaRegistroEnElHistorial() {
        givenOrder(OrderStatus.PREPARANDO, null);
        givenUserOwnsRestaurant(RESTAURANT_ID);
        when(orderRepository.markReadyForPickup(any(), any(), any(), any())).thenReturn(false);

        assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Listo para retiro", RESTAURANTE, USER_ID));

        verifyNoInteractions(statusHistory);
    }

    /** La tienda toma todo pedido pagado (queda en Preparando); si no puede prepararlo, lo rechaza desde ahi. */
    @Test
    void restaurantePropietario_puedeRechazarUnPedidoQueYaTomoEnPreparando() {
        givenOrder(OrderStatus.PREPARANDO, null);
        givenUserOwnsRestaurant(RESTAURANT_ID);
        useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID);
        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.PREPARANDO, OrderStatus.RECHAZADO);
    }

    /** Rechazar es decision del restaurante aunque ya haya repartidor: el pedido queda rechazado y se cierra su ruta. */
    @Test
    void restaurante_puedeRechazarUnPedidoYaTomadoPorUnRepartidor_yLaRutaSeCancela() {
        givenOrder(OrderStatus.LISTO_PARA_RETIRO, DELIVERY_ID);
        givenUserOwnsRestaurant(RESTAURANT_ID);

        useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RECHAZADO);
        verify(deliveryPort).closeRoute(ORDER_ID, "Rechazado");
        verify(deliveryPort, never()).updateRouteStatusByOrder(any(), anyString());
        verify(eventPublisher).publish(eq("order.status.updated"), any());
    }

    @Test
    void restaurante_puedeRechazarEnPreparandoConRepartidorYSeCierraLaRuta() {
        givenOrder(OrderStatus.PREPARANDO, DELIVERY_ID);
        givenUserOwnsRestaurant(RESTAURANT_ID);

        useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.PREPARANDO, OrderStatus.RECHAZADO);
        verify(deliveryPort).closeRoute(ORDER_ID, "Rechazado");
    }

    @Test
    void rechazarSinRepartidorTambienCierraLaRuta() {
        givenOrder(OrderStatus.PREPARANDO, null);
        givenUserOwnsRestaurant(RESTAURANT_ID);

        useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID);

        verify(deliveryPort).closeRoute(ORDER_ID, "Rechazado");
    }

    /** Si Delivery falla, la excepcion sube (la transaccion deshace el rechazo) y no se publica nada. */
    @Test
    void siDeliveryFallaAlCerrarLaRuta_noSePublicaElRechazo() {
        givenOrder(OrderStatus.LISTO_PARA_RETIRO, DELIVERY_ID);
        givenUserOwnsRestaurant(RESTAURANT_ID);
        org.mockito.Mockito.doThrow(new IllegalStateException("delivery caido"))
                .when(deliveryPort).closeRoute(any(), any());

        assertThrows(IllegalStateException.class,
                () -> useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID));

        verify(eventPublisher, never()).publish(any(), any());
    }

    /** El cliente en cambio no puede cancelar un pedido que ya tiene repartidor: lo gestiona soporte. */
    @Test
    void cliente_noPuedeCancelarUnPedidoQueYaTieneRepartidor() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, DELIVERY_ID);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));

        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID));

        assertTrue(ex.getMessage().contains("contacta a soporte"));
        assertNothingPersisted();
    }

    @Test
    void restaurantePropietario_puedeRechazarPedidoNuevo() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, null);
        givenUserOwnsRestaurant(RESTAURANT_ID);
        useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID);
        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.RECHAZADO);
    }

    @Test
    void otroRestaurante_noPuedeRechazar() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, null);
        givenUserOwnsRestaurant(UUID.randomUUID());
        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Rechazado", RESTAURANTE, USER_ID));
        assertNothingPersisted();
    }

    @Test
    void pedidoNuevoConRepartidor_noPuedeCancelarse() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, DELIVERY_ID);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID));
        assertNothingPersisted();
    }

    @Test
    void pedidoPreparando_elClienteNoPuedeCancelarlo_soloLaTiendaLoRechaza() {
        givenOrder(OrderStatus.PREPARANDO, null);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        assertThrows(OrderDomainException.class, () -> useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID));
        assertNothingPersisted();
    }

    @Test
    void cambioConcurrente_noPublicaNiSincroniza() {
        givenOrder(OrderStatus.NUEVO_PEDIDO, null);
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        when(orderRepository.updateStatusIfCurrent(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.CANCELADO)).thenReturn(false);
        assertThrows(OrderDomainException.class, () -> useCase.execute(ORDER_ID, "Cancelado", Set.of(Role.CLIENTE), USER_ID));
        verify(deliveryPort, never()).updateRouteStatusByOrder(any(), anyString());
        verify(eventPublisher, never()).publish(anyString(), any());
    }

    @Test
    void transicionValida_persisteSincronizaRutaYPublicaEvento() {
        givenOrderWithStatus(OrderStatus.NUEVO_PEDIDO);
        givenUserOwnsRestaurant(RESTAURANT_ID);

        useCase.execute(ORDER_ID, "Preparando", RESTAURANTE, USER_ID);

        // Pedido antiguo aceptado a mano: registra la hora de toma, pero NO fija la espera de repartidor (aun no esta listo).
        verify(orderRepository).acceptByStore(ORDER_ID, OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO, NOW, null);
        verify(deliveryPort).updateRouteStatusByOrder(ORDER_ID, "Preparando");

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publish(eq("order.status.updated"), eventCaptor.capture());
        OrderStatusUpdatedEvent event = (OrderStatusUpdatedEvent) eventCaptor.getValue();
        assertEquals(ORDER_ID, event.getOrderId());
        assertEquals("Nuevo pedido", event.getPreviousStatus());
        assertEquals("Preparando", event.getNewStatus());
    }

    @Test
    void estadoInvalido_lanzaExcepcionSinTocarRepositorio() {
        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Estado inexistente", RESTAURANTE, USER_ID));

        assertEquals("Estado no valido: Estado inexistente", ex.getMessage());
        verify(orderRepository, never()).findById(any());
        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
    }

    @Test
    void pedidoNoEncontrado_lanzaExcepcion() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Preparando", RESTAURANTE, USER_ID));

        assertEquals("Pedido no encontrado", ex.getMessage());
        verify(orderRepository, never()).updateStatusIfCurrent(any(), any(), any());
    }

    @Test
    void rolQueNoPuedeFijarElEstado_lanzaForbiddenYNoPersiste() {
        givenOrderWithStatus(OrderStatus.NUEVO_PEDIDO);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Preparando", REPARTIDOR, USER_ID));

        assertNothingPersisted();
    }

    @Test
    void clienteNoPuedeCambiarEstados() {
        givenOrderWithStatus(OrderStatus.RETIRADO);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Entregado", Set.of(Role.CLIENTE), USER_ID));

        assertNothingPersisted();
    }

    @Test
    void usuarioSinRoles_lanzaForbidden() {
        givenOrderWithStatus(OrderStatus.NUEVO_PEDIDO);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Preparando", Set.of(), USER_ID));

        assertNothingPersisted();
    }

    /** IDOR (riesgo #15): un Restaurante no puede cambiar pedidos de OTRO restaurante. */
    @Test
    void restauranteQueNoEsDuenoDelPedido_lanzaForbiddenYNoPersiste() {
        givenOrderWithStatus(OrderStatus.NUEVO_PEDIDO);
        givenUserOwnsRestaurant(UUID.randomUUID());

        StatusTransitionForbiddenException ex = assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Preparando", RESTAURANTE, USER_ID));

        assertEquals("No puedes modificar pedidos de otro restaurante", ex.getMessage());
        assertNothingPersisted();
    }

    @Test
    void restauranteSinRestauranteAsociado_lanzaForbidden() {
        givenOrderWithStatus(OrderStatus.NUEVO_PEDIDO);
        givenUserOwnsRestaurant(null);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Preparando", RESTAURANTE, USER_ID));

        assertNothingPersisted();
    }

    /** El ownership de restaurante solo aplica al rol Restaurante, no al Repartidor. */
    @Test
    void repartidor_noConsultaOwnershipDeRestaurante() {
        givenOrderWithStatus(OrderStatus.LISTO_PARA_RETIRO);
        givenUserIsDelivery(DELIVERY_ID);

        useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RETIRADO);
        verify(catalogPort, never()).checkRestaurantMembership(any(), any());
    }

    /**
     * Usuario multirol (admin@demo.cl): al retirar un pedido actúa como Repartidor, así que
     * no se le exige ser dueño del restaurante aunque también tenga el rol Restaurante.
     */
    @Test
    void usuarioMultirol_actuandoComoRepartidor_noRequiereOwnership() {
        givenOrderWithStatus(OrderStatus.LISTO_PARA_RETIRO);
        givenUserIsDelivery(DELIVERY_ID);

        useCase.execute(ORDER_ID, "Retirado", Set.of(Role.RESTAURANTE, Role.REPARTIDOR), USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RETIRADO);
        verify(catalogPort, never()).checkRestaurantMembership(any(), any());
    }

    @Test
    void operadorConDosLocales_puedeActualizarPedidoDeSegundoLocal_yTercerLocalAjenoLanza403() {
        UUID secondStore = UUID.randomUUID();
        UUID secondOrderId = UUID.randomUUID();
        Order secondStoreOrder = Order.builder().id(secondOrderId).clientId(CLIENT_ID).restaurantId(secondStore)
                .status(OrderStatus.NUEVO_PEDIDO).receptionMode(ReceptionMode.NORMAL).build();
        when(orderRepository.findById(secondOrderId)).thenReturn(Optional.of(secondStoreOrder));
        when(catalogPort.checkRestaurantMembership(USER_ID, secondStore)).thenReturn(true);

        useCase.execute(secondOrderId, "Preparando", RESTAURANTE, USER_ID);
        verify(orderRepository).acceptByStore(eq(secondOrderId), eq(OrderStatus.NUEVO_PEDIDO),
                eq(OrderStatus.PREPARANDO), any(), any());

        UUID foreignStore = UUID.randomUUID();
        UUID foreignOrderId = UUID.randomUUID();
        Order foreignOrder = Order.builder().id(foreignOrderId).clientId(CLIENT_ID).restaurantId(foreignStore)
                .status(OrderStatus.NUEVO_PEDIDO).receptionMode(ReceptionMode.NORMAL).build();
        when(orderRepository.findById(foreignOrderId)).thenReturn(Optional.of(foreignOrder));
        when(catalogPort.checkRestaurantMembership(USER_ID, foreignStore)).thenReturn(false);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(foreignOrderId, "Preparando", RESTAURANTE, USER_ID));
    }

    /** Rol autorizado para el destino, pero el estado actual no lo permite → 409 (dominio). */
    @Test
    void transicionInvalidaParaElEstadoActual_lanzaExcepcionDeDominio() {
        givenOrderWithStatus(OrderStatus.ENTREGADO);
        givenUserIsDelivery(DELIVERY_ID);

        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID));

        assertTrue(ex.getMessage().startsWith("Transicion de estado no permitida"), ex.getMessage());
        assertNothingPersisted();
    }

    // ---------------------------------------------------------------
    // Acuerdo con delivery-service (Sebastián): el Repartidor solo puede cambiar el estado
    // de los pedidos asignados a él (Order.deliveryId == su delivery.id).
    // ---------------------------------------------------------------

    @Test
    void repartidorAsignado_puedeCambiarEstado() {
        givenOrderWithStatus(OrderStatus.LISTO_PARA_RETIRO);
        givenUserIsDelivery(DELIVERY_ID);

        useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RETIRADO);
    }

    /** Modo NORMAL: el codigo es publico (000000), asi que PUT /status sigue entregando. */
    @Test
    void pedidoNormal_entregadoPorCambioDeEstado_seEntregaYSincronizaLaRuta() {
        givenOrder(OrderStatus.RETIRADO, DELIVERY_ID, ReceptionMode.NORMAL);
        givenUserIsDelivery(DELIVERY_ID);

        useCase.execute(ORDER_ID, "Entregado", REPARTIDOR, USER_ID);

        verify(orderRepository).updateStatusIfCurrent(ORDER_ID, OrderStatus.RETIRADO, OrderStatus.ENTREGADO);
        verify(deliveryPort).updateRouteStatusByOrder(ORDER_ID, "Entregado");
    }

    /** Modo SEGURO: ENTREGADO solo se alcanza con el codigo (POST /api/orders/{id}/deliver). */
    @Test
    void pedidoSeguro_entregado_noSePuedeFijarPorCambioDeEstado_requiereCodigo() {
        givenOrder(OrderStatus.RETIRADO, DELIVERY_ID, ReceptionMode.SEGURO);
        givenUserIsDelivery(DELIVERY_ID);

        OrderDomainException ex = assertThrows(OrderDomainException.class,
                () -> useCase.execute(ORDER_ID, "Entregado", REPARTIDOR, USER_ID));

        assertTrue(ex.getMessage().toLowerCase().contains("transicion de estado no permitida"), ex.getMessage());
        assertTrue(ex.getMessage().contains("codigo de verificacion"), ex.getMessage());
        assertNothingPersisted();
    }

    @Test
    void repartidorNoAsignadoAlPedido_lanzaForbiddenYNoPersiste() {
        givenOrderWithStatus(OrderStatus.LISTO_PARA_RETIRO);
        givenUserIsDelivery(UUID.randomUUID());

        StatusTransitionForbiddenException ex = assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID));

        assertEquals("No puedes modificar pedidos asignados a otro repartidor", ex.getMessage());
        assertNothingPersisted();
    }

    /** Un pedido que nadie tomó todavía no puede ser retirado: primero hay que hacer el claim. */
    @Test
    void pedidoSinRepartidorAsignado_lanzaForbidden() {
        givenOrder(OrderStatus.LISTO_PARA_RETIRO, null);
        givenUserIsDelivery(DELIVERY_ID);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID));

        assertNothingPersisted();
    }

    @Test
    void usuarioConRolRepartidorSinPerfilDeRepartidor_lanzaForbidden() {
        givenOrderWithStatus(OrderStatus.LISTO_PARA_RETIRO);
        givenUserIsDelivery(null);

        assertThrows(StatusTransitionForbiddenException.class,
                () -> useCase.execute(ORDER_ID, "Retirado", REPARTIDOR, USER_ID));

        assertNothingPersisted();
    }
}
