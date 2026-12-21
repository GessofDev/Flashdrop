package cl.flashdrop.orders.config;

import cl.flashdrop.orders.application.usecase.support.CreateSupportTicketUseCase;
import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase;
import cl.flashdrop.orders.application.usecase.support.UserSupportTicketsUseCase;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.CurrentUserResolver;
import cl.flashdrop.orders.infrastructure.api.InternalSupportController;
import cl.flashdrop.orders.infrastructure.api.SupportTicketController;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cadena real de seguridad para soporte: {@code /api/support/**} exige JWT (antes caia en {@code denyAll}) y
 * {@code /api/internal/support/**} exige la clave interna.
 */
@WebMvcTest(controllers = {SupportTicketController.class, InternalSupportController.class})
@Import({SecurityConfig.class, JwtValidationFilter.class, InternalApiKeyFilter.class, CurrentUserResolver.class})
class SupportSecurityIntegrationTest {

    private static final WireMockServer AUTH_SERVER =
            new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        AUTH_SERVER.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("auth.service.url", () -> "http://localhost:" + AUTH_SERVER.port());
        registry.add("internal.api.key", () -> "test-internal-key");
    }

    @AfterAll
    static void stopAuthServer() {
        AUTH_SERVER.stop();
    }

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CreateSupportTicketUseCase createUseCase;
    @MockBean
    private UserSupportTicketsUseCase userTickets;
    @MockBean
    private InternalSupportTicketsUseCase internalTickets;
    @MockBean
    private SupportOrderDetailUseCase orderDetail;
    @MockBean
    private SupportReleaseOrderUseCase releaseOrder;
    @MockBean
    private SearchSupportOrdersUseCase searchOrders;
    @MockBean
    private GetSupportRestaurantMetricsUseCase restaurantMetrics;

    @BeforeEach
    void resetAuthStub() {
        AUTH_SERVER.resetAll();
    }

    private static String jwtFor(long userId) {
        String header = base64Url("{\"alg\":\"none\"}");
        String payload = base64Url("{\"sub\":\"" + userId + "\",\"roles\":[\"Cliente\"]}");
        return header + "." + payload + ".sig";
    }

    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * InternalApiKeyFilter decide por {@code getServletPath()}: Tomcat lo llena con la ruta completa (servlet en
     * "/"), pero MockMvc lo deja vacio. Se replica lo que hace Tomcat para probar el filtro de verdad.
     */
    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder internal(String path) {
        return get(path).servletPath(path);
    }

    @Test
    void misReportes_sinJwt_es401() throws Exception {
        mockMvc.perform(get("/api/support/tickets"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        verifyNoInteractions(userTickets);
    }

    @Test
    void misReportes_conJwt_pasa_yUsaElUsuarioDelToken() throws Exception {
        AUTH_SERVER.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/auth/validate"))
                .willReturn(aResponse().withStatus(200)));
        when(userTickets.list(eq(IdConverter.toUuid(9L)), anyInt(), anyInt())).thenReturn(List.of());

        mockMvc.perform(get("/api/support/tickets").header("Authorization", "Bearer " + jwtFor(9L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        verify(userTickets).list(IdConverter.toUuid(9L), 0, 20);
    }

    @Test
    void interno_sinClave_es403() throws Exception {
        mockMvc.perform(internal("/api/internal/support/tickets"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(internalTickets);
    }

    @Test
    void interno_conClave_pasa() throws Exception {
        when(internalTickets.sync(isNull(), isNull(), anyInt()))
                .thenReturn(new InternalSupportTicketsUseCase.SyncPage(List.of(),
                        OffsetDateTime.parse("2000-01-01T00:00:00Z"), 0));
        mockMvc.perform(internal("/api/internal/support/tickets").header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tickets").isArray());
    }
}
