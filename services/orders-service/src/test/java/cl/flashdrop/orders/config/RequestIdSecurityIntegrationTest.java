package cl.flashdrop.orders.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import cl.flashdrop.orders.application.usecase.support.CreateSupportTicketUseCase;
import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase;
import cl.flashdrop.orders.application.usecase.support.UserSupportTicketsUseCase;
import cl.flashdrop.orders.infrastructure.api.CurrentUserResolver;
import cl.flashdrop.orders.infrastructure.api.InternalSupportController;
import cl.flashdrop.orders.infrastructure.api.SupportTicketController;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El código de la solicitud debe salir en las líneas de log de los rechazos de seguridad (403 por clave interna y 401 por
 * token), que se escriben antes de llegar a cualquier controlador: prueba que {@link RequestIdFilter} corre primero.
 */
@WebMvcTest(controllers = {SupportTicketController.class, InternalSupportController.class})
@Import({SecurityConfig.class, JwtValidationFilter.class, InternalApiKeyFilter.class, CurrentUserResolver.class,
        RequestIdFilter.class})
class RequestIdSecurityIntegrationTest {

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

    /** Guarda el código que tenía el MDC en el instante en que se escribió cada línea. */
    private static final class CapturingAppender extends AppenderBase<ILoggingEvent> {
        final List<String> idsOfWarnings = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();

        @Override
        protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            warnings.add(event.getFormattedMessage());
            idsOfWarnings.add(event.getMDCPropertyMap().get(RequestIdFilter.MDC_KEY));
        }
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

    private final CapturingAppender appender = new CapturingAppender();
    private final Logger apiKeyLogger = (Logger) LoggerFactory.getLogger(InternalApiKeyFilter.class);
    private final Logger jwtLogger = (Logger) LoggerFactory.getLogger(JwtValidationFilter.class);

    @BeforeEach
    void attachAppender() {
        AUTH_SERVER.resetAll();
        appender.setContext(apiKeyLogger.getLoggerContext());
        appender.start();
        apiKeyLogger.addAppender(appender);
        jwtLogger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        apiKeyLogger.detachAppender(appender);
        jwtLogger.detachAppender(appender);
        appender.stop();
    }

    /** Tomcat llena {@code getServletPath()}; MockMvc no. Se replica para que el filtro de clave interna decida bien. */
    private static MockHttpServletRequestBuilder internal(String path) {
        return get(path).servletPath(path);
    }

    @Test
    void rechazo403PorClaveInterna_llevaElCodigoRecibido() throws Exception {
        mockMvc.perform(internal("/api/internal/support/tickets").header("X-Request-Id", "portal-abc-123"))
                .andExpect(status().isForbidden());

        assertEquals(1, appender.warnings.size(), appender.warnings.toString());
        assertTrue(appender.warnings.get(0).contains("Acceso denegado"));
        assertEquals("portal-abc-123", appender.idsOfWarnings.get(0));
    }

    @Test
    void rechazo403_conCodigoInvalido_llevaUnoGenerado() throws Exception {
        mockMvc.perform(internal("/api/internal/support/tickets").header("X-Request-Id", "no valido;"))
                .andExpect(status().isForbidden());

        String id = appender.idsOfWarnings.get(0);
        assertFalse(id == null || id.isBlank());
        assertTrue(id.matches("[0-9a-f-]{36}"), id);
    }

    @Test
    void rechazo401PorTokenQueAuthNoValida_llevaElCodigoRecibido() throws Exception {
        AUTH_SERVER.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/auth/validate"))
                .willReturn(aResponse().withStatus(401)));

        mockMvc.perform(get("/api/support/tickets")
                        .header("Authorization", "Bearer token-invalido")
                        .header("X-Request-Id", "portal-xyz-789"))
                .andExpect(status().isUnauthorized());

        assertEquals(1, appender.warnings.size(), appender.warnings.toString());
        assertTrue(appender.warnings.get(0).contains("Auth service validation failed"));
        assertEquals("portal-xyz-789", appender.idsOfWarnings.get(0));
    }

    @Test
    void despuesDeLaSolicitud_elCodigoYaNoQuedaEnElHilo() throws Exception {
        mockMvc.perform(internal("/api/internal/support/tickets").header("X-Request-Id", "portal-abc-123"))
                .andExpect(status().isForbidden());

        assertNull(org.slf4j.MDC.get(RequestIdFilter.MDC_KEY));
    }
}
