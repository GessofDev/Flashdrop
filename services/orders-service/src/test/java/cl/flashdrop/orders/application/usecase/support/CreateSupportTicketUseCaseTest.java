package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.application.service.OrderParticipation;
import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CreateSupportTicketUseCaseTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final String TEXT = "El pedido figura entregado pero no llego";

    private final SupportTicketRepositoryPort tickets = mock(SupportTicketRepositoryPort.class);
    private final OrderRepositoryPort orders = mock(OrderRepositoryPort.class);
    private final OrderParticipation participation = mock(OrderParticipation.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC);
    private final CreateSupportTicketUseCase useCase = new CreateSupportTicketUseCase(tickets, orders, participation,
            new SupportSettings(5, 20, 7, 24), clock);
    private final Order order = Order.builder().id(ORDER_ID).build();

    @BeforeEach
    void setUp() {
        when(orders.findById(ORDER_ID)).thenReturn(Optional.of(order));
        when(participation.participates(order, USER, Role.CLIENTE)).thenReturn(true);
        when(tickets.findActive(any(), any(), any())).thenReturn(Optional.empty());
        when(tickets.findByReporterAndIdempotencyKey(any(), any())).thenReturn(Optional.empty());
        when(tickets.save(any())).thenAnswer(inv -> ((SupportTicket) inv.getArgument(0)).toBuilder().id(57L).build());
    }

    private CreateSupportTicketUseCase.Command command(String key) {
        return new CreateSupportTicketUseCase.Command(USER, Set.of(Role.CLIENTE), null, ORDER_ID,
                TicketCategory.PEDIDO_NO_LLEGA, TEXT, key);
    }

    @Test
    void creaElTicket() {
        CreateSupportTicketUseCase.Result result = useCase.execute(command("k1"));
        assertFalse(result.replayed());
        assertEquals("SOP-57", result.ticket().code());
        assertEquals(Role.CLIENTE, result.ticket().getReporterRole());
        verify(tickets).save(argThat(t -> "k1".equals(t.getIdempotencyKey())));
    }

    @Test
    void mismaLlave_devuelveElMismoTicket_sinCrearOtro() {
        SupportTicket existing = SupportTicket.open(ORDER_ID, USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                TEXT, "k1", clock.instant().atOffset(ZoneOffset.UTC)).toBuilder().id(9L).build();
        when(tickets.findByReporterAndIdempotencyKey(USER, "k1")).thenReturn(Optional.of(existing));
        CreateSupportTicketUseCase.Result result = useCase.execute(command("k1"));
        assertTrue(result.replayed());
        assertEquals(9L, result.ticket().getId());
        verify(tickets, never()).save(any());
    }

    @Test
    void quienNoParticipa_recibe404() {
        when(participation.participates(order, USER, Role.CLIENTE)).thenReturn(false);
        assertThrows(TicketNotFoundException.class, () -> useCase.execute(command(null)));
        verify(tickets, never()).save(any());
    }

    @Test
    void pedidoInexistente_recibe404() {
        when(orders.findById(ORDER_ID)).thenReturn(Optional.empty());
        assertThrows(TicketNotFoundException.class, () -> useCase.execute(command(null)));
    }

    @Test
    void ticketActivoIgual_es409ConElIdExistente() {
        SupportTicket active = SupportTicket.open(ORDER_ID, USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                TEXT, null, clock.instant().atOffset(ZoneOffset.UTC)).toBuilder().id(31L).build();
        when(tickets.findActive(USER, ORDER_ID, TicketCategory.PEDIDO_NO_LLEGA)).thenReturn(Optional.of(active));
        TicketConflictException ex = assertThrows(TicketConflictException.class, () -> useCase.execute(command(null)));
        assertEquals(31L, ex.getExistingTicketId());
    }

    @Test
    void sobreElLimitePorHora_es429() {
        when(tickets.countCreatedSince(eq(USER), any())).thenReturn(5L);
        assertThrows(TicketRateLimitException.class, () -> useCase.execute(command(null)));
        verify(tickets, never()).save(any());
    }

    @Test
    void carreraConLaMismaLlave_devuelveAlGanador() {
        SupportTicket winner = SupportTicket.open(ORDER_ID, USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                TEXT, "k1", clock.instant().atOffset(ZoneOffset.UTC)).toBuilder().id(77L).build();
        doThrow(new DataIntegrityViolationException("uq_support_tickets_idempotency")).when(tickets).save(any());
        when(tickets.findByReporterAndIdempotencyKey(USER, "k1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        CreateSupportTicketUseCase.Result result = useCase.execute(command("k1"));
        assertTrue(result.replayed());
        assertEquals(77L, result.ticket().getId());
    }

    @Test
    void carreraSinLlave_conTicketActivo_es409() {
        SupportTicket winner = SupportTicket.open(ORDER_ID, USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                TEXT, null, clock.instant().atOffset(ZoneOffset.UTC)).toBuilder().id(78L).build();
        doThrow(new DataIntegrityViolationException("uq_support_tickets_active")).when(tickets).save(any());
        when(tickets.findActive(USER, ORDER_ID, TicketCategory.PEDIDO_NO_LLEGA))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        TicketConflictException ex = assertThrows(TicketConflictException.class, () -> useCase.execute(command(null)));
        assertEquals(78L, ex.getExistingTicketId());
    }

    @Test
    void llaveDemasiadoLarga_es400() {
        assertThrows(TicketValidationException.class, () -> useCase.execute(command("x".repeat(65))));
    }

    @Test
    void resolveRole() {
        assertEquals(Role.CLIENTE, CreateSupportTicketUseCase.resolveRole(Set.of(Role.CLIENTE), null));
        assertEquals(Role.REPARTIDOR, CreateSupportTicketUseCase.resolveRole(
                Set.of(Role.CLIENTE, Role.REPARTIDOR), Role.REPARTIDOR));
        // El admin tiene los tres roles: tiene que decir con cual reporta.
        assertThrows(TicketValidationException.class, () -> CreateSupportTicketUseCase.resolveRole(
                Set.of(Role.CLIENTE, Role.REPARTIDOR, Role.RESTAURANTE), null));
        // No puede declarar un rol que su JWT no tiene.
        assertThrows(TicketValidationException.class, () -> CreateSupportTicketUseCase.resolveRole(
                Set.of(Role.CLIENTE), Role.REPARTIDOR));
        assertThrows(TicketValidationException.class, () -> CreateSupportTicketUseCase.resolveRole(
                Set.of(Role.SOPORTE), null));
    }
}
