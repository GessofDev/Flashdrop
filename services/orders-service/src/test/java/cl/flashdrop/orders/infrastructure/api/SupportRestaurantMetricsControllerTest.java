package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.Metrics;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.ReasonCount;
import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SupportRestaurantMetricsControllerTest {

    private final GetSupportRestaurantMetricsUseCase metrics = mock(GetSupportRestaurantMetricsUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new InternalSupportController(mock(InternalSupportTicketsUseCase.class),
                        mock(SupportOrderDetailUseCase.class), mock(SupportReleaseOrderUseCase.class),
                        mock(SearchSupportOrdersUseCase.class), metrics))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void respondeConElContratoAcordado() throws Exception {
        when(metrics.execute(eq(9L), any(), any())).thenReturn(new Metrics(9, OffsetDateTime.parse("2026-11-21T00:00:00Z"),
                OffsetDateTime.parse("2026-12-21T00:00:00Z"), 120, 18, 6, new BigDecimal("0.1500"),
                List.of(new ReasonCount("SIN_STOCK", 11), new ReasonCount("SIN_MOTIVO", 7)),
                List.of(new ReasonCount("NO_STORE_RESPONSE", 4), new ReasonCount("SIN_MOTIVO", 2))));

        mvc.perform(get("/api/internal/support/restaurants/9/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurantId").value(9))
                .andExpect(jsonPath("$.from").exists())
                .andExpect(jsonPath("$.to").exists())
                .andExpect(jsonPath("$.totalOrders").value(120))
                .andExpect(jsonPath("$.rejectedOrders").value(18))
                .andExpect(jsonPath("$.cancelledOrders").value(6))
                .andExpect(jsonPath("$.rejectionRate").value(0.15))
                .andExpect(jsonPath("$.rejectionReasons[0].reason").value("SIN_STOCK"))
                .andExpect(jsonPath("$.rejectionReasons[0].count").value(11))
                .andExpect(jsonPath("$.cancelReasons[0].reason").value("NO_STORE_RESPONSE"))
                .andExpect(jsonPath("$.cancelReasons[1].reason").value("SIN_MOTIVO"));
    }

    @Test
    void pasaLasFechasConZona_yUnaFechaSinZonaEs400() throws Exception {
        when(metrics.execute(eq(9L), any(), any())).thenReturn(new Metrics(9, OffsetDateTime.now(), OffsetDateTime.now(),
                0, 0, 0, BigDecimal.ZERO, List.of(), List.of()));

        mvc.perform(get("/api/internal/support/restaurants/9/metrics").param("from", "2026-12-01T00:00:00Z")
                .param("to", "2026-12-31T00:00:00-03:00")).andExpect(status().isOk());
        verify(metrics).execute(9L, OffsetDateTime.parse("2026-12-01T00:00:00Z"), OffsetDateTime.parse("2026-12-31T00:00:00-03:00"));

        mvc.perform(get("/api/internal/support/restaurants/9/metrics").param("from", "2026-12-01")).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(metrics);
    }

    @Test
    void idNoNumerico_oRechazoDelCasoDeUso_es400() throws Exception {
        mvc.perform(get("/api/internal/support/restaurants/abc/metrics")).andExpect(status().isBadRequest());
        doThrow(new TicketValidationException("from no puede ser posterior a to")).when(metrics).execute(eq(9L), any(), any());
        mvc.perform(get("/api/internal/support/restaurants/9/metrics")).andExpect(status().isBadRequest());
    }
}
