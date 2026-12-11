package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.application.OrderEnricher;
import cl.flashdrop.orders.domain.exception.ForbiddenOperationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * "Mis pedidos": cada usuario ve solo lo suyo según los roles de su token. Un Restaurante ve
 * los pedidos de su restaurante, un Cliente los que hizo, y nunca se listan todos los pedidos.
 */
@ExtendWith(MockitoExtension.class)
class ListOrdersUseCaseTest {

    @Mock
    private OrderRepositoryPort orderRepository;
    @Mock
    private CatalogPort catalogPort;
    @Mock
    private ClientPort clientPort;

    private ListOrdersUseCase useCase;

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID RESTAURANT_ID = UUID.randomUUID();
    private static final UUID CLIENT_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        useCase = new ListOrdersUseCase(orderRepository, catalogPort, clientPort,
                new OrderEnricher(catalogPort, clientPort));
        org.mockito.Mockito.lenient().when(clientPort.findClientById(any())).thenReturn(Optional.empty());
    }

    private static Order order(UUID id, UUID restaurantId, UUID clientId) {
        return Order.builder().id(id).restaurantId(restaurantId).clientId(clientId).build();
    }

    @Test
    void restaurante_veLosPedidosDeSuRestaurante() {
        when(catalogPort.findOperableRestaurantIdsByUserId(USER_ID)).thenReturn(List.of(RESTAURANT_ID));
        when(orderRepository.findVisibleToStore(RESTAURANT_ID))
                .thenReturn(List.of(order(UUID.randomUUID(), RESTAURANT_ID, UUID.randomUUID())));
        when(catalogPort.findRestaurantById(RESTAURANT_ID))
                .thenReturn(Optional.of(RestaurantInfo.builder().restaurantId(RESTAURANT_ID).name("Burgers").build()));

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE));

        assertEquals(1, result.size());
        assertEquals("Burgers", result.get(0).getRestaurantInfo().getName());
        verify(orderRepository, never()).findByClientId(any());
    }

    @Test
    void restauranteSinRestaurante_recibeListaVacia_yNoSeListanTodosLosPedidos() {
        when(catalogPort.findOperableRestaurantIdsByUserId(USER_ID)).thenReturn(List.of());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE));

        assertTrue(result.isEmpty());
        verify(orderRepository, never()).findVisibleToStore(any());
    }

    @Test
    void restauranteConDosLocales_agregaPedidosDeAmbosSinDuplicados() {
        UUID secondStore = UUID.randomUUID();
        Order o1 = order(UUID.randomUUID(), RESTAURANT_ID, UUID.randomUUID());
        Order o2 = order(UUID.randomUUID(), secondStore, UUID.randomUUID());
        when(catalogPort.findOperableRestaurantIdsByUserId(USER_ID)).thenReturn(List.of(RESTAURANT_ID, secondStore));
        when(orderRepository.findVisibleToStore(RESTAURANT_ID)).thenReturn(List.of(o1));
        when(orderRepository.findVisibleToStore(secondStore)).thenReturn(List.of(o2, o1));
        when(catalogPort.findRestaurantById(any())).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE));

        assertEquals(List.of(o1.getId(), o2.getId()), result.stream().map(Order::getId).toList());
    }

    @Test
    void restauranteConLocalSolicitadoPropio_filtraSoloEseLocal() {
        Order o1 = order(UUID.randomUUID(), RESTAURANT_ID, UUID.randomUUID());
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        when(orderRepository.findVisibleToStore(RESTAURANT_ID)).thenReturn(List.of(o1));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE), RESTAURANT_ID);

        assertEquals(List.of(o1.getId()), result.stream().map(Order::getId).toList());
        verify(catalogPort, never()).findOperableRestaurantIdsByUserId(any());
    }

    @Test
    void restauranteConLocalSolicitadoAjeno_lanzaForbidden() {
        UUID foreignStore = UUID.randomUUID();
        when(catalogPort.checkRestaurantMembership(USER_ID, foreignStore)).thenReturn(false);

        org.junit.jupiter.api.Assertions.assertThrows(ForbiddenOperationException.class,
                () -> useCase.execute(USER_ID, Set.of(Role.RESTAURANTE), foreignStore));
        verify(orderRepository, never()).findVisibleToStore(any());
    }

    @Test
    void cliente_veSoloLosPedidosQueElHizo() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        Order mine = order(UUID.randomUUID(), RESTAURANT_ID, CLIENT_ID);
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(mine));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.CLIENTE));

        assertEquals(List.of(mine.getId()), result.stream().map(Order::getId).toList());
        verify(orderRepository, never()).findVisibleToStore(any());
        verify(catalogPort, never()).findOperableRestaurantIdsByUserId(any());
    }

    @Test
    void clienteSinPerfil_recibeListaVacia() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.CLIENTE));

        assertTrue(result.isEmpty());
        verify(orderRepository, never()).findByClientId(any());
    }

    @Test
    void usuarioConAmbosRoles_veLaUnionSinDuplicados() {
        UUID shared = UUID.randomUUID();
        UUID onlyRestaurant = UUID.randomUUID();
        UUID onlyClient = UUID.randomUUID();
        when(catalogPort.findOperableRestaurantIdsByUserId(USER_ID)).thenReturn(List.of(RESTAURANT_ID));
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        when(orderRepository.findVisibleToStore(RESTAURANT_ID)).thenReturn(List.of(
                order(shared, RESTAURANT_ID, CLIENT_ID), order(onlyRestaurant, RESTAURANT_ID, UUID.randomUUID())));
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(
                order(shared, RESTAURANT_ID, CLIENT_ID), order(onlyClient, UUID.randomUUID(), CLIENT_ID)));
        when(catalogPort.findRestaurantById(any())).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE, Role.CLIENTE));

        assertEquals(List.of(shared, onlyRestaurant, onlyClient), result.stream().map(Order::getId).toList());
    }

    @Test
    void repartidorSolo_noVeNingunPedidoPorEstaVia() {
        List<Order> result = useCase.execute(USER_ID, Set.of(Role.REPARTIDOR));

        assertTrue(result.isEmpty());
        verify(orderRepository, never()).findVisibleToStore(any());
        verify(orderRepository, never()).findByClientId(any());
    }

    private static Order orderAt(String createdAt, OrderStatus status) {
        return Order.builder().id(UUID.randomUUID()).restaurantId(RESTAURANT_ID).clientId(CLIENT_ID)
                .status(status).createdAt(java.time.OffsetDateTime.parse(createdAt)).build();
    }

    @Test
    void cliente_recibeSusPedidosDelMasNuevoAlMasAntiguo() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        Order old = orderAt("2026-12-01T10:00:00Z", OrderStatus.ENTREGADO);
        Order mid = orderAt("2026-12-05T10:00:00Z", OrderStatus.ENTREGADO);
        Order recent = orderAt("2026-12-10T10:00:00Z", OrderStatus.NUEVO_PEDIDO);
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(mid, recent, old));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.CLIENTE));

        assertEquals(List.of(recent.getId(), mid.getId(), old.getId()), result.stream().map(Order::getId).toList());
    }

    @Test
    void usuarioConAmbosRoles_recibeLaUnionOrdenadaPorFecha() {
        when(catalogPort.findOperableRestaurantIdsByUserId(USER_ID)).thenReturn(List.of(RESTAURANT_ID));
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        Order storeOrder = orderAt("2026-12-03T10:00:00Z", OrderStatus.PREPARANDO);
        Order clientOrder = orderAt("2026-12-09T10:00:00Z", OrderStatus.NUEVO_PEDIDO);
        when(orderRepository.findVisibleToStore(RESTAURANT_ID)).thenReturn(List.of(storeOrder));
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(clientOrder));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        List<Order> result = useCase.execute(USER_ID, Set.of(Role.RESTAURANTE, Role.CLIENTE));

        assertEquals(List.of(clientOrder.getId(), storeOrder.getId()), result.stream().map(Order::getId).toList());
    }

    @Test
    void restauranteConFiltroDeEstado_pideSoloEsosEstadosAlRepositorio() {
        Set<OrderStatus> active = Set.of(OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO);
        Order open = orderAt("2026-12-10T10:00:00Z", OrderStatus.PREPARANDO);
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        when(orderRepository.findVisibleToStore(RESTAURANT_ID, active)).thenReturn(List.of(open));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        OrderPage result = useCase.page(USER_ID, Set.of(Role.RESTAURANTE), RESTAURANT_ID,
                new OrderListQuery(active, null, null));

        assertEquals(List.of(open.getId()), result.orders().stream().map(Order::getId).toList());
        verify(orderRepository, never()).findVisibleToStore(RESTAURANT_ID);
    }

    @Test
    void clienteConFiltroDeEstado_descartaLosPedidosDeOtrosEstados() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        Order delivered = orderAt("2026-12-01T10:00:00Z", OrderStatus.ENTREGADO);
        Order open = orderAt("2026-12-02T10:00:00Z", OrderStatus.NUEVO_PEDIDO);
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(open, delivered));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        OrderPage result = useCase.page(USER_ID, Set.of(Role.CLIENTE), null,
                new OrderListQuery(Set.of(OrderStatus.ENTREGADO), null, null));

        assertEquals(List.of(delivered.getId()), result.orders().stream().map(Order::getId).toList());
        assertEquals(1, result.total());
    }

    @Test
    void paginacion_devuelveSoloLaPaginaPedida_yElTotal() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        List<Order> all = new java.util.ArrayList<>();
        for (int day = 1; day <= 5; day++) {
            all.add(orderAt("2026-12-0" + day + "T10:00:00Z", OrderStatus.ENTREGADO));
        }
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(all);
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        OrderPage second = useCase.page(USER_ID, Set.of(Role.CLIENTE), null, new OrderListQuery(null, 1, 2));
        OrderPage beyond = useCase.page(USER_ID, Set.of(Role.CLIENTE), null, new OrderListQuery(null, 9, 2));

        // Del mas nuevo (dia 5) al mas antiguo: la pagina 1 de tamano 2 trae los dias 3 y 2.
        assertEquals(List.of(all.get(2).getId(), all.get(1).getId()),
                second.orders().stream().map(Order::getId).toList());
        assertEquals(5, second.total());
        assertTrue(beyond.orders().isEmpty());
    }

    @Test
    void lista_consultaCadaLocalYCadaClienteUnaSolaVez() {
        when(clientPort.findClientIdByUserId(USER_ID)).thenReturn(Optional.of(CLIENT_ID));
        when(orderRepository.findByClientId(CLIENT_ID)).thenReturn(List.of(
                orderAt("2026-12-01T10:00:00Z", OrderStatus.ENTREGADO),
                orderAt("2026-12-02T10:00:00Z", OrderStatus.ENTREGADO),
                orderAt("2026-12-03T10:00:00Z", OrderStatus.ENTREGADO)));
        when(catalogPort.findRestaurantById(RESTAURANT_ID)).thenReturn(Optional.empty());

        useCase.execute(USER_ID, Set.of(Role.CLIENTE));

        verify(catalogPort, org.mockito.Mockito.times(1)).findRestaurantById(RESTAURANT_ID);
        verify(clientPort, org.mockito.Mockito.times(1)).findClientById(CLIENT_ID);
    }
}
