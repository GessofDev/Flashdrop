package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.domain.exception.SupportConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SupportReleaseControllerTest {

    private static final UUID ORDER = IdConverter.toUuid(41L);
    private static final UUID COURIER = IdConverter.toUuid(3L);
    private static final String BODY = "{\"courierId\":3,\"reason\":\"Repartidor bloqueado por soporte\"}";

    private final SupportReleaseOrderUseCase release = mock(SupportReleaseOrderUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new InternalSupportController(
                        mock(InternalSupportTicketsUseCase.class), mock(SupportOrderDetailUseCase.class), release,
                        mock(cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase.class),
                        mock(cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private static Order order() {
        return Order.builder().id(ORDER).status(OrderStatus.LISTO_PARA_RETIRO).build();
    }

    private org.springframework.test.web.servlet.ResultActions call(String id, String body) throws Exception {
        return mvc.perform(post("/api/internal/support/orders/" + id + "/release")
                .header("X-Support-Actor", "agente@flashdrop.cl").header("Idempotency-Key", "k1")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void liberar_devuelve200ConElResultado_yPasaLosHeadersAlCasoDeUso() throws Exception {
        when(release.execute(eq(ORDER), eq(COURIER), any(), any(), any()))
                .thenReturn(new SupportReleaseOrderUseCase.Result(order(), false));

        call("41", BODY).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(41))
                .andExpect(jsonPath("$.courierId").value(3))
                .andExpect(jsonPath("$.orderStatus").value("Listo para retiro"))
                .andExpect(jsonPath("$.alreadyReleased").value(false));

        verify(release).execute(ORDER, COURIER, "agente@flashdrop.cl", "k1", "Repartidor bloqueado por soporte");
    }

    @Test
    void liberar_yaLiberado_informaAlreadyReleased() throws Exception {
        when(release.execute(any(), any(), any(), any(), any()))
                .thenReturn(new SupportReleaseOrderUseCase.Result(order(), true));
        call("41", BODY).andExpect(status().isOk()).andExpect(jsonPath("$.alreadyReleased").value(true));
    }

    @Test
    void liberar_conflicto_es409() throws Exception {
        when(release.execute(any(), any(), any(), any(), any()))
                .thenThrow(new SupportConflictException("El pedido ya no se puede liberar"));
        call("41", BODY).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void liberar_pedidoInexistente_es404() throws Exception {
        when(release.execute(any(), any(), any(), any(), any())).thenThrow(new TicketNotFoundException("Pedido no encontrado"));
        call("41", BODY).andExpect(status().isNotFound());
    }

    @Test
    void liberar_deliveryNoResponde_es503() throws Exception {
        when(release.execute(any(), any(), any(), any(), any()))
                .thenThrow(new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Delivery no responde"));
        call("41", BODY).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void liberar_headersOMotivoInvalidos_es400() throws Exception {
        when(release.execute(any(), any(), any(), any(), any())).thenThrow(new TicketValidationException("X-Support-Actor debe ser el correo"));
        call("41", BODY).andExpect(status().isBadRequest());
    }

    @Test
    void liberar_sinCourierIdOConCourierNegativo_es400_sinLlamarAlCasoDeUso() throws Exception {
        call("41", "{\"reason\":\"Repartidor bloqueado por soporte\"}").andExpect(status().isBadRequest());
        call("41", "{\"courierId\":-1,\"reason\":\"Repartidor bloqueado por soporte\"}").andExpect(status().isBadRequest());
        call("41", "{\"courierId\":\"abc\"}").andExpect(status().isBadRequest());
        verifyNoInteractions(release);
    }
}
