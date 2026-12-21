package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SupportOrderSearchControllerTest {

    private final SearchSupportOrdersUseCase search = mock(SearchSupportOrdersUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new InternalSupportController(mock(InternalSupportTicketsUseCase.class),
                        mock(SupportOrderDetailUseCase.class), mock(SupportReleaseOrderUseCase.class), search,
                        mock(cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private static SearchSupportOrdersUseCase.Result oneResult() {
        var row = new SupportOrderRow(IdConverter.toUuid(41), OrderStatus.CANCELADO,
                OffsetDateTime.parse("2026-12-11T15:00:00Z"), IdConverter.toUuid(9), IdConverter.toUuid(70), "Ñuñoa",
                IdConverter.toUuid(3), new BigDecimal("14000"), "ANULADO_TRAS_RETIRO", "Accidente en el camino");
        return new SearchSupportOrdersUseCase.Result(
                List.of(new SearchSupportOrdersUseCase.Item(row, "Sushi Prueba", "Ana P.")), 0, 20, 1, 1);
    }

    @Test
    void respondeConElContratoAcordado_ySinDatosPersonales() throws Exception {
        when(search.execute(any())).thenReturn(oneResult());

        mvc.perform(get("/api/internal/support/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(41))
                .andExpect(jsonPath("$.items[0].code").value("FD-41"))
                .andExpect(jsonPath("$.items[0].status").value("Cancelado"))
                .andExpect(jsonPath("$.items[0].createdAt").exists())
                .andExpect(jsonPath("$.items[0].restaurantId").value(9))
                .andExpect(jsonPath("$.items[0].restaurantName").value("Sushi Prueba"))
                .andExpect(jsonPath("$.items[0].clientName").value("Ana P."))
                .andExpect(jsonPath("$.items[0].commune").value("Ñuñoa"))
                .andExpect(jsonPath("$.items[0].courierId").value(3))
                .andExpect(jsonPath("$.items[0].total").value(14000))
                .andExpect(jsonPath("$.items[0].cancelReason").value("ANULADO_TRAS_RETIRO"))
                .andExpect(jsonPath("$.items[0].cancelReasonText").value("Accidente en el camino"))
                .andExpect(jsonPath("$.items[0].address").doesNotExist())
                .andExpect(jsonPath("$.items[0].phone").doesNotExist())
                .andExpect(jsonPath("$.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.items[0].deliveryCode").doesNotExist())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void pasaLosFiltrosYUsaPagina0YTamano20PorDefecto() throws Exception {
        when(search.execute(any())).thenReturn(oneResult());

        mvc.perform(get("/api/internal/support/orders").param("q", "FD-41").param("status", "Cancelado")
                .param("from", "2026-12-01T00:00:00Z").param("to", "2026-12-31T00:00:00-03:00")
                .param("restaurantId", "9").param("courierId", "3")).andExpect(status().isOk());

        ArgumentCaptor<SearchSupportOrdersUseCase.Criteria> captor = ArgumentCaptor.forClass(SearchSupportOrdersUseCase.Criteria.class);
        verify(search).execute(captor.capture());
        var c = captor.getValue();
        assertEquals("FD-41", c.q());
        assertEquals("Cancelado", c.status());
        assertEquals(OffsetDateTime.parse("2026-12-01T00:00:00Z"), c.from());
        assertEquals(OffsetDateTime.parse("2026-12-31T00:00:00-03:00"), c.to());
        assertEquals(9L, c.restaurantId());
        assertEquals(3L, c.courierId());
        assertEquals(0, c.page());
        assertEquals(20, c.size());
    }

    @Test
    void fechaSinZonaOMalFormada_es400_sinLlamarAlCasoDeUso() throws Exception {
        mvc.perform(get("/api/internal/support/orders").param("from", "2026-12-01T00:00:00")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/internal/support/orders").param("to", "2026-12-01")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/internal/support/orders").param("from", "ayer")).andExpect(status().isBadRequest());
        verifyNoInteractions(search);
    }

    @Test
    void parametrosNoNumericos_son400() throws Exception {
        mvc.perform(get("/api/internal/support/orders").param("restaurantId", "abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/internal/support/orders").param("size", "x")).andExpect(status().isBadRequest());
        verifyNoInteractions(search);
    }

    @Test
    void erroresDelCasoDeUso_seTraducen() throws Exception {
        when(search.execute(any())).thenThrow(new TicketValidationException("size debe estar entre 1 y 50"));
        mvc.perform(get("/api/internal/support/orders")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        org.mockito.Mockito.doThrow(new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Auth no responde"))
                .when(search).execute(any());
        mvc.perform(get("/api/internal/support/orders").param("q", "Ana")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("SERVICE_UNAVAILABLE"));
    }
}
