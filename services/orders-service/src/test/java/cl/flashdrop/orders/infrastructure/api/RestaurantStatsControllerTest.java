package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.dto.OperationsStats;
import cl.flashdrop.orders.application.dto.PeakHoursStats;
import cl.flashdrop.orders.application.dto.StatsExportResult;
import cl.flashdrop.orders.application.dto.StatsOverview;
import cl.flashdrop.orders.application.dto.SupportTicketsStats;
import cl.flashdrop.orders.application.dto.ZonesAndCustomersStats;
import cl.flashdrop.orders.application.usecase.GetRestaurantStatsUseCase;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RestaurantStatsControllerTest {

    @Mock private GetRestaurantStatsUseCase statsUseCase;

    private MockMvc mockMvc;

    private static final long USER_ID = 2L;
    private static final UUID USER_UUID = IdConverter.toUuid(USER_ID);
    private static final UUID RESTAURANT_ID = IdConverter.toUuid(7L);
    private static final String FROM = "2026-12-01T00:00:00Z";
    private static final String TO = "2026-12-31T23:59:59Z";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new RestaurantStatsController(statsUseCase, new CurrentUserResolver()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateAs(String... roles) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(USER_ID), null,
                Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList()));
    }

    @Test
    void getOverview_withoutRestaurantRole_returns403() throws Exception {
        authenticateAs("Cliente");

        mockMvc.perform(get("/api/orders/restaurants/7/stats/overview")
                        .param("from", FROM)
                        .param("to", TO))
                .andExpect(status().isForbidden());
    }

    @Test
    void getOverview_withRestaurantRole_returnsEnvelope() throws Exception {
        authenticateAs("Restaurante");
        OffsetDateTime fromDt = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime toDt = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
        when(statsUseCase.executeOverview(eq(USER_UUID), eq(RESTAURANT_ID), any(), any(), eq("week"), eq("America/Santiago")))
                .thenReturn(new StatsOverview(
                        RESTAURANT_ID, fromDt, toDt, "week", "America/Santiago",
                        3L, new BigDecimal("15000"),
                        List.of(new StatsOverview.PeriodPoint("2026-12-01", 3L, new BigDecimal("15000"))),
                        Map.of("Entregado", 3L),
                        new StatsOverview.RefundStats(new BigDecimal("2000"), Map.of("HECHO", 1L), Map.of("PARCIAL", 1L), Map.of("F17", 1L))));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/overview")
                        .param("from", FROM)
                        .param("to", TO)
                        .param("groupBy", "week"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalOrders").value(3))
                .andExpect(jsonPath("$.data.refunds.totalAmount").value(2000))
                .andExpect(jsonPath("$.data.byPeriod[0].period").value("2026-12-01"));
    }

    @Test
    void getPeakHours_withRestaurantRole_returnsCells() throws Exception {
        authenticateAs("Restaurante");
        OffsetDateTime fromDt = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime toDt = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
        when(statsUseCase.executePeakHours(eq(USER_UUID), eq(RESTAURANT_ID), any(), any(), eq("UTC")))
                .thenReturn(new PeakHoursStats(
                        RESTAURANT_ID, fromDt, toDt, "UTC",
                        List.of(new PeakHoursStats.PeakHourCell(2, 13, 4L, new BigDecimal("40000")))));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/peak-hours")
                        .param("from", FROM)
                        .param("to", TO)
                        .param("tz", "UTC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cells[0].weekday").value(2))
                .andExpect(jsonPath("$.data.cells[0].hour").value(13))
                .andExpect(jsonPath("$.data.cells[0].orderCount").value(4));
    }

    @Test
    void getSlice2Endpoints_withRestaurantRole_returnEnvelopes() throws Exception {
        authenticateAs("Restaurante");
        OffsetDateTime fromDt = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime toDt = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
        when(statsUseCase.executeOperations(eq(USER_UUID), eq(RESTAURANT_ID), any(), any()))
                .thenReturn(new OperationsStats(
                        RESTAURANT_ID, fromDt, toDt, 2L, 120.0, 1L, 0.5, 300.0, 1L, 1L, fromDt,
                        List.of(), Map.of("RESTAURANTE", 2L)));
        when(statsUseCase.executeZonesAndCustomers(eq(USER_UUID), eq(RESTAURANT_ID), any(), any()))
                .thenReturn(new ZonesAndCustomersStats(
                        RESTAURANT_ID, fromDt, toDt, 2L, new BigDecimal("3.00"), 1L, 1L, List.of()));
        when(statsUseCase.executeSupportTickets(eq(USER_UUID), eq(RESTAURANT_ID), any(), any()))
                .thenReturn(new SupportTicketsStats(
                        RESTAURANT_ID, fromDt, toDt, SupportTicketsStats.SCOPE_ORDER_LINKED_ONLY,
                        1L, Map.of("RESUELTO", 1L), Map.of(), Map.of(), 600.0));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/operations").param("from", FROM).param("to", TO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avgAcceptanceSeconds").value(120.0))
                .andExpect(jsonPath("$.data.ordersWithoutHistoryCount").value(1));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/zones-and-customers").param("from", FROM).param("to", TO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newCustomers").value(1))
                .andExpect(jsonPath("$.data.returningCustomers").value(1));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/support-tickets").param("from", FROM).param("to", TO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scope").value("ORDER_LINKED_ONLY"))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void exportCsv_withRestaurantRole_returnsCsvAttachmentWithBom() throws Exception {
        authenticateAs("Restaurante");
        when(statsUseCase.executeExportCsv(eq(USER_UUID), eq(RESTAURANT_ID), eq("products"), any(), any(), eq("America/Santiago")))
                .thenReturn(new StatsExportResult(
                        "restaurant-7-products-2026-12-01_2026-12-31.csv",
                        "product_id,product_name,quantity_sold,revenue\n"));

        mockMvc.perform(get("/api/orders/restaurants/7/stats/export")
                        .param("dataset", "products")
                        .param("from", FROM)
                        .param("to", TO))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"restaurant-7-products-2026-12-01_2026-12-31.csv\""))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string("\uFEFFproduct_id,product_name,quantity_sold,revenue\n"));

        verify(statsUseCase).executeExportCsv(eq(USER_UUID), eq(RESTAURANT_ID), eq("products"), any(), any(), eq("America/Santiago"));
    }
}
