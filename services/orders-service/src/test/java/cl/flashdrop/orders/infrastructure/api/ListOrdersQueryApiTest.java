package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.CreateOrderUseCase;
import cl.flashdrop.orders.application.usecase.GetOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.ListAvailableOrdersUseCase;
import cl.flashdrop.orders.application.usecase.ListOrdersUseCase;
import cl.flashdrop.orders.application.usecase.OrderListQuery;
import cl.flashdrop.orders.application.usecase.OrderPage;
import cl.flashdrop.orders.application.usecase.UpdateOrderStatusUseCase;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Filtros de {@code GET /api/orders}: {@code status}, {@code page} y {@code size}. */
@ExtendWith(MockitoExtension.class)
class ListOrdersQueryApiTest {

    private static final UUID USER = IdConverter.toUuid(42L);

    @Mock private ListOrdersUseCase listOrdersUseCase;
    @Mock private CreateOrderUseCase createOrderUseCase;
    @Mock private GetOrderDetailUseCase getOrderDetailUseCase;
    @Mock private UpdateOrderStatusUseCase updateOrderStatusUseCase;
    @Mock private ListAvailableOrdersUseCase listAvailableOrdersUseCase;

    private MockMvc api;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "42", null, List.of(new SimpleGrantedAuthority("ROLE_Restaurante"))));
        api = MockMvcBuilders.standaloneSetup(new OrderController(createOrderUseCase, getOrderDetailUseCase,
                        listOrdersUseCase, updateOrderStatusUseCase, null, new CurrentUserResolver(),
                        listAvailableOrdersUseCase))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listar_sinParametros_usaElCaminoDeSiempre() throws Exception {
        when(listOrdersUseCase.execute(eq(USER), anySet())).thenReturn(List.of());

        api.perform(get("/api/orders").param("view", "restaurant")).andExpect(status().isOk());

        verify(listOrdersUseCase, never()).page(any(), any(), any(), any());
    }

    @Test
    void listar_conEstadosSeparadosPorComa_losPasaAlCasoDeUso() throws Exception {
        when(listOrdersUseCase.page(eq(USER), anySet(), any(), any()))
                .thenReturn(new OrderPage(List.of(), 0));

        api.perform(get("/api/orders").param("view", "restaurant")
                        .param("status", "Nuevo pedido, Preparando").param("page", "1").param("size", "20"))
                .andExpect(status().isOk());

        ArgumentCaptor<OrderListQuery> query = ArgumentCaptor.forClass(OrderListQuery.class);
        verify(listOrdersUseCase).page(eq(USER), eq(Set.of(Role.RESTAURANTE)), any(), query.capture());
        assertEquals(Set.of(OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO), query.getValue().statuses());
        assertEquals(1, query.getValue().page());
        assertEquals(20, query.getValue().size());
    }

    @Test
    void listar_conEstadoDesconocido_responde400() throws Exception {
        api.perform(get("/api/orders").param("status", "Volando")).andExpect(status().isBadRequest());

        verify(listOrdersUseCase, never()).page(any(), any(), any(), any());
    }

    @Test
    void listar_conTamanoFueraDeRango_responde400() throws Exception {
        api.perform(get("/api/orders").param("page", "0").param("size", "101")).andExpect(status().isBadRequest());
        api.perform(get("/api/orders").param("page", "0").param("size", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void listar_conPaginaSinTamano_responde400() throws Exception {
        api.perform(get("/api/orders").param("page", "2")).andExpect(status().isBadRequest());
    }
}
