package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.CreateOrderUseCase;
import cl.flashdrop.orders.application.usecase.GetOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.ListAvailableOrdersUseCase;
import cl.flashdrop.orders.application.usecase.ListOrdersUseCase;
import cl.flashdrop.orders.application.usecase.UpdateOrderStatusUseCase;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.DeliveryHttpClientAdapter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataClientRepository;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** QA del comercio: D-27 (usuario del repartidor) y D-16 (motivo en la API). */
@ExtendWith(MockitoExtension.class)
class CourierAndRejectionReasonApiTest {

    private static final UUID ORDER_ID = IdConverter.toUuid(501L);

    @Mock private OrderRepositoryPort orderRepository;
    @Mock private DeliveryPort deliveryPort;
    @Mock private UpdateOrderStatusUseCase updateOrderStatusUseCase;
    @Mock private CreateOrderUseCase createOrderUseCase;
    @Mock private GetOrderDetailUseCase getOrderDetailUseCase;
    @Mock private ListOrdersUseCase listOrdersUseCase;
    @Mock private ListAvailableOrdersUseCase listAvailableOrdersUseCase;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ D-27

    private MockMvc summaryApi() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("deliveryPort", deliveryPort));
        ObjectProvider<SpringDataClientRepository> noClients = beans.getBeanProvider(SpringDataClientRepository.class);
        return MockMvcBuilders.standaloneSetup(new InternalOrderSummaryController(
                        orderRepository, noClients, beans.getBeanProvider(DeliveryPort.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private void deliveredOrder(UUID deliveryId) {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(Order.builder()
                .id(ORDER_ID)
                .clientId(IdConverter.toUuid(10L))
                .restaurantId(IdConverter.toUuid(7L))
                .deliveryId(deliveryId)
                .status(OrderStatus.ENTREGADO)
                .build()));
    }

    /** Asi sale el pedido de la base: con deliveryId y sin deliveryInfo. */
    @Test
    void resumen_resuelveElUsuarioDelRepartidorPreguntandoADelivery() throws Exception {
        deliveredOrder(IdConverter.toUuid(9L));
        when(deliveryPort.findUserIdByDeliveryId(IdConverter.toUuid(9L)))
                .thenReturn(Optional.of(IdConverter.toUuid(42L)));

        summaryApi().perform(get("/api/internal/orders/501"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courierUserId").value(42));
    }

    @Test
    void resumen_siDeliveryFallaRespondeIgualSinRepartidor() throws Exception {
        deliveredOrder(IdConverter.toUuid(9L));
        when(deliveryPort.findUserIdByDeliveryId(IdConverter.toUuid(9L)))
                .thenThrow(new IllegalStateException("caido"));

        summaryApi().perform(get("/api/internal/orders/501"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courierUserId").doesNotExist());
    }

    @Test
    void adaptador_leeElUsuarioDelPerfilDeRepartidor() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://delivery");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://delivery/api/internal/delivery-persons/9"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"id\":9,\"userId\":\"42\",\"vehicle\":\"MOTO\"}}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://delivery/api/internal/delivery-persons/10"))
                .andRespond(withResourceNotFound());
        DeliveryHttpClientAdapter adapter = new DeliveryHttpClientAdapter(builder.build());

        assertEquals(Optional.of(IdConverter.toUuid(42L)), adapter.findUserIdByDeliveryId(IdConverter.toUuid(9L)));
        assertTrue(adapter.findUserIdByDeliveryId(IdConverter.toUuid(10L)).isEmpty());
        server.verify();
    }

    // ------------------------------------------------------------------ D-16

    private OrderController orderController() {
        return new OrderController(createOrderUseCase, getOrderDetailUseCase, listOrdersUseCase,
                updateOrderStatusUseCase, null, new CurrentUserResolver(), listAvailableOrdersUseCase);
    }

    @Test
    void api_entregaElMotivoAlCasoDeUso() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "42", null, List.of(new SimpleGrantedAuthority("ROLE_Restaurante"))));
        MockMvc api = MockMvcBuilders.standaloneSetup(orderController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        api.perform(put("/api/orders/501/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"Rechazado\",\"reasonCode\":\"OTRO\",\"reasonText\":\"Horno\"}"))
                .andExpect(status().isOk());

        verify(updateOrderStatusUseCase).execute(ORDER_ID, "Rechazado", Set.of(Role.RESTAURANTE),
                IdConverter.toUuid(42L), "OTRO", "Horno");
    }

    @Test
    void api_rechazaUnDetalleDemasiadoLargo() throws Exception {
        MockMvc api = MockMvcBuilders.standaloneSetup(orderController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        api.perform(put("/api/orders/501/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"Rechazado\",\"reasonCode\":\"OTRO\",\"reasonText\":\""
                                + "x".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mensajeDeCancelacion_usaElMotivoOElTextoEscrito() {
        assertEquals("Sin stock", mensaje("SIN_STOCK", null));
        assertEquals("Se quemo el horno", mensaje("OTRO", "Se quemo el horno"));
        assertEquals("No se encontro un repartidor a tiempo", mensaje("NO_COURIER", null));
    }

    private static String mensaje(String code, String text) {
        Order order = Order.builder().cancelReason(code).cancelReasonText(text).build();
        return ReflectionTestUtils.invokeMethod(OrderController.class, "cancelMessage", order);
    }
}
