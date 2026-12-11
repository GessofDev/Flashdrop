package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SupportTicketsUseCasesTest {

    private static final UUID USER = IdConverter.toUuid(42L);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-10T12:00:00Z");

    private final SupportTicketRepositoryPort tickets = mock(SupportTicketRepositoryPort.class);
    private final OrderRepositoryPort orders = mock(OrderRepositoryPort.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
    private final SupportSettings settings = new SupportSettings(5, 20, 7, 24);
    private final TicketViews views = new TicketViews(tickets, orders);
    private final UserSupportTicketsUseCase user = new UserSupportTicketsUseCase(tickets, views, settings, clock);
    private final InternalSupportTicketsUseCase internal = new InternalSupportTicketsUseCase(tickets, views, clock);
    private SupportTicket ticket;

    @BeforeEach
    void setUp() {
        ticket = SupportTicket.open(null, USER, Role.CLIENTE, TicketCategory.ACCESO_CUENTA,
                "No puedo entrar a mi cuenta", null, NOW.minusHours(1)).toBuilder().id(5L).build();
        when(tickets.findById(5L)).thenReturn(Optional.of(ticket));
        when(tickets.findByIdForUpdate(5L)).thenReturn(Optional.of(ticket));
        when(tickets.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(tickets.findMessages(5L)).thenReturn(List.of());
    }

    @Test
    void usuario_noVeTicketsAjenos() {
        assertThrows(TicketNotFoundException.class, () -> user.get(UUID.randomUUID(), 5L));
        assertThrows(TicketNotFoundException.class, () -> user.reply(UUID.randomUUID(), 5L, "Hola de nuevo"));
        verify(tickets, never()).addMessage(any());
    }

    @Test
    void usuario_responde_conSuUserIdComoAutor() {
        user.reply(USER, 5L, "  Sigo sin poder entrar  ");
        verify(tickets).addMessage(argThat(m -> m.authorType() == SupportMessage.AuthorType.USUARIO
                && "42".equals(m.author()) && "Sigo sin poder entrar".equals(m.body())));
        assertEquals(NOW, ticket.getLastUserMessageAt());
    }

    @Test
    void usuario_limiteDeMensajes_es429() {
        when(tickets.countUserMessagesSince(eq(5L), any())).thenReturn(20L);
        assertThrows(TicketRateLimitException.class, () -> user.reply(USER, 5L, "Hola de nuevo"));
    }

    @Test
    void usuario_listado_acotaElTamano() {
        when(tickets.findByReporter(USER, 0, 50)).thenReturn(List.of(ticket));
        assertEquals(1, user.list(USER, -3, 500).size());
        verify(tickets).findByReporter(USER, 0, 50);
    }

    @Test
    void soporte_exigeActorConCorreo() {
        assertThrows(TicketValidationException.class, () -> internal.reply(5L, null, "Hola"));
        assertThrows(TicketValidationException.class, () -> internal.reply(5L, "sin-arroba", "Hola"));
        verify(tickets, never()).addMessage(any());
    }

    @Test
    void soporte_responde_yQuedaEsperandoUsuario() {
        internal.reply(5L, "agente@gessof.cl", "Te enviamos un enlace para recuperar la clave");
        assertEquals(TicketStatus.ESPERANDO_USUARIO, ticket.getStatus());
        verify(tickets).addMessage(argThat(m -> m.authorType() == SupportMessage.AuthorType.SOPORTE
                && "agente@gessof.cl".equals(m.author())));
    }

    @Test
    void soporte_versionVieja_es409() {
        assertThrows(TicketConflictException.class, () -> internal.update(5L, "agente@gessof.cl",
                new InternalSupportTicketsUseCase.Change(7, TicketStatus.EN_ATENCION, null, null, null)));
    }

    @Test
    void sync_sinNovedades_devuelveElMismoCursor() {
        when(tickets.findUpdatedAfter(any(), anyLong(), anyInt())).thenReturn(List.of());
        InternalSupportTicketsUseCase.SyncPage page = internal.sync(NOW, 9L, 100);
        assertTrue(page.tickets().isEmpty());
        assertEquals(NOW, page.nextSince());
        assertEquals(9L, page.nextAfterId());
    }

    @Test
    void sync_avanzaElCursorAlUltimoTicket_yAcotaElLimite() {
        when(tickets.findUpdatedAfter(InternalSupportTicketsUseCase.BEGINNING, 0, 200)).thenReturn(List.of(ticket));
        InternalSupportTicketsUseCase.SyncPage page = internal.sync(null, null, 5000);
        assertEquals(1, page.tickets().size());
        assertEquals(ticket.getUpdatedAt(), page.nextSince());
        assertEquals(5L, page.nextAfterId());
    }

    @Test
    void mantenimiento_cierraLosResueltosVencidos() {
        SupportTicket resolved = ticket.toBuilder().id(6L).build();
        resolved.applySupportChange(0, TicketStatus.RESUELTO, null, null, "Se restablecio el acceso", NOW.minusDays(8));
        when(tickets.findResolvedBefore(NOW.minusDays(7), SupportTicketMaintenanceJob.BATCH_SIZE))
                .thenReturn(List.of(resolved));
        SupportTicketMaintenanceJob job = new SupportTicketMaintenanceJob(tickets, settings, clock);
        assertEquals(1, job.closeExpiredResolved());
        assertEquals(TicketStatus.CERRADO, resolved.getStatus());
        job.anonymizeExpiredClosed();
        verify(tickets).anonymizeClosedBefore(NOW.minusMonths(24), NOW);
    }
}
