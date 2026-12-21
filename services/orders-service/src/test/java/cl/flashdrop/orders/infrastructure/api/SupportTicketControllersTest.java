package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.CreateSupportTicketUseCase;
import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase;
import cl.flashdrop.orders.application.usecase.support.TicketView;
import cl.flashdrop.orders.application.usecase.support.UserSupportTicketsUseCase;
import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SupportTicketControllersTest {

    private static final UUID USER = IdConverter.toUuid(42L);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-10T12:00:00Z");

    private final CreateSupportTicketUseCase create = mock(CreateSupportTicketUseCase.class);
    private final UserSupportTicketsUseCase user = mock(UserSupportTicketsUseCase.class);
    private final InternalSupportTicketsUseCase internal = mock(InternalSupportTicketsUseCase.class);
    private final SupportOrderDetailUseCase orderDetail = mock(SupportOrderDetailUseCase.class);
    private final SupportReleaseOrderUseCase releaseOrder = mock(SupportReleaseOrderUseCase.class);
    private final SearchSupportOrdersUseCase searchOrders = mock(SearchSupportOrdersUseCase.class);
    private final GetSupportRestaurantMetricsUseCase restaurantMetrics = mock(GetSupportRestaurantMetricsUseCase.class);
    private final CurrentUserResolver currentUser = mock(CurrentUserResolver.class);
    private MockMvc mvc;
    private SupportTicket ticket;
    private TicketView view;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(
                        new SupportTicketController(create, user, currentUser),
                        new InternalSupportController(internal, orderDetail, releaseOrder, searchOrders, restaurantMetrics))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        when(currentUser.requireCurrentUserId()).thenReturn(USER);
        when(currentUser.requireCurrentRoles()).thenReturn(Set.of(Role.CLIENTE));
        ticket = SupportTicket.open(IdConverter.toUuid(124L), USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                "El pedido figura entregado pero no llego", null, NOW).toBuilder().id(57L)
                .assignedTo("agente@gessof.cl").build();
        view = new TicketView(ticket, List.of(SupportMessage.fromSupport(57L, "agente@gessof.cl", "Lo revisamos", NOW)),
                new TicketView.OrderSummary(124L, "FD-124", "Entregado"));
    }

    @Test
    void crear_devuelve201_sinDatosInternos() throws Exception {
        when(create.execute(any())).thenReturn(new CreateSupportTicketUseCase.Result(ticket, false));
        when(user.get(USER, 57L)).thenReturn(view);

        mvc.perform(post("/api/support/tickets").header("Idempotency-Key", "k1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"124\",\"category\":\"pedido_no_llega\","
                                + "\"description\":\"El pedido figura entregado pero no llego\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("SOP-57"))
                .andExpect(jsonPath("$.data.orderCode").value("FD-124"))
                .andExpect(jsonPath("$.data.status").value("ABIERTO"))
                .andExpect(jsonPath("$.data.messages[0].fromSupport").value(true))
                .andExpect(jsonPath("$.data.messages[0].author").doesNotExist())
                .andExpect(jsonPath("$.data.assignedTo").doesNotExist());

        verify(create).execute(argThat(c -> c.orderId().equals(IdConverter.toUuid(124L))
                && c.category() == TicketCategory.PEDIDO_NO_LLEGA && "k1".equals(c.idempotencyKey())
                && c.as() == null));
    }

    @Test
    void crear_categoriaInvalida_es400() throws Exception {
        mvc.perform(post("/api/support/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"NO_EXISTE\",\"description\":\"Descripcion valida larga\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        verifyNoInteractions(create);
    }

    @Test
    void crear_sinDescripcion_es400() throws Exception {
        mvc.perform(post("/api/support/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"OTRO\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void crear_duplicado_es409ConElTicketExistente() throws Exception {
        when(create.execute(any())).thenThrow(new TicketConflictException("Ya tienes un reporte abierto", 31L));
        mvc.perform(post("/api/support/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"124\",\"category\":\"PEDIDO_NO_LLEGA\","
                                + "\"description\":\"El pedido figura entregado pero no llego\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.existingTicketId").value(31));
    }

    @Test
    void crear_limite_es429_yPedidoAjeno_es404() throws Exception {
        String body = "{\"orderId\":\"124\",\"category\":\"PEDIDO_NO_LLEGA\","
                + "\"description\":\"El pedido figura entregado pero no llego\"}";
        when(create.execute(any())).thenThrow(new TicketRateLimitException("limite"));
        mvc.perform(post("/api/support/tickets").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());
        reset(create);
        when(create.execute(any())).thenThrow(new TicketNotFoundException("Pedido no encontrado"));
        mvc.perform(post("/api/support/tickets").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void listar_yResponder() throws Exception {
        when(user.list(USER, 0, 20)).thenReturn(List.of(view));
        mvc.perform(get("/api/support/tickets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("SOP-57"));

        when(user.reply(USER, 57L, "Sigo esperando")).thenReturn(view);
        mvc.perform(post("/api/support/tickets/57/messages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"body\":\"Sigo esperando\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void interno_sync_yDetalle() throws Exception {
        when(internal.sync(OffsetDateTime.parse("2026-12-10T00:00Z"), 3L, 50))
                .thenReturn(new InternalSupportTicketsUseCase.SyncPage(List.of(view), NOW, 57L));
        mvc.perform(get("/api/internal/support/tickets").param("since", "2026-12-10T00:00Z")
                        .param("afterId", "3").param("limit", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tickets[0].assignedTo").value("agente@gessof.cl"))
                .andExpect(jsonPath("$.tickets[0].reporterUserId").value(42))
                .andExpect(jsonPath("$.tickets[0].messages[0].author").value("agente@gessof.cl"))
                .andExpect(jsonPath("$.nextAfterId").value(57));
    }

    @Test
    void interno_sinceInvalido_es400() throws Exception {
        mvc.perform(get("/api/internal/support/tickets").param("since", "ayer"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void interno_responder_pasaElActor_yActualizar() throws Exception {
        when(internal.reply(57L, "agente@gessof.cl", "Lo revisamos")).thenReturn(view);
        mvc.perform(post("/api/internal/support/tickets/57/messages").header("X-Support-Actor", "agente@gessof.cl")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Lo revisamos\"}"))
                .andExpect(status().isCreated());

        when(internal.update(eq(57L), eq("agente@gessof.cl"), any())).thenReturn(view);
        mvc.perform(patch("/api/internal/support/tickets/57").header("X-Support-Actor", "agente@gessof.cl")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"status\":\"en_atencion\",\"priority\":\"BAJA\"}"))
                .andExpect(status().isOk());
        verify(internal).update(eq(57L), eq("agente@gessof.cl"), argThat(c -> c.version() == 0
                && c.status() == TicketStatus.EN_ATENCION && c.resolutionSummary() == null));
    }

    @Test
    void interno_sinActor_es400_yEstadoInvalido_es400() throws Exception {
        when(internal.reply(eq(57L), isNull(), any())).thenThrow(new TicketValidationException("X-Support-Actor"));
        mvc.perform(post("/api/internal/support/tickets/57/messages")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Hola\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/internal/support/tickets/57").header("X-Support-Actor", "agente@gessof.cl")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"status\":\"BORRADO\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/internal/support/tickets/57").header("X-Support-Actor", "agente@gessof.cl")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESUELTO\"}"))
                .andExpect(status().isBadRequest());
    }
}
