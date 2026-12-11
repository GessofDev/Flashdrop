package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportText;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketPriority;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/** Lo que hace el portal de soporte por la API interna: sincronizar, ver, responder y cambiar tickets. */
@Slf4j
@Service
@RequiredArgsConstructor
public class InternalSupportTicketsUseCase {

    public static final int MAX_SYNC_LIMIT = 200;
    static final int MAX_ACTOR_LENGTH = 120;
    /** Antes del primer ticket: el portal arranca sin cursor. */
    static final OffsetDateTime BEGINNING = OffsetDateTime.parse("2000-01-01T00:00:00Z");

    public record SyncPage(List<TicketView> tickets, OffsetDateTime nextSince, long nextAfterId) {
    }

    public record Change(long version, TicketStatus status, TicketPriority priority, String assignedTo,
                         String resolutionSummary) {
    }

    private final SupportTicketRepositoryPort tickets;
    private final TicketViews views;
    private final Clock clock;

    /** Tickets creados o cambiados despues del cursor. Si no hay nada nuevo, el cursor vuelve igual. */
    @Transactional(readOnly = true)
    public SyncPage sync(OffsetDateTime since, Long afterId, int limit) {
        OffsetDateTime from = since == null ? BEGINNING : since;
        long after = afterId == null ? 0 : afterId;
        int safeLimit = Math.max(1, Math.min(MAX_SYNC_LIMIT, limit));
        List<SupportTicket> page = tickets.findUpdatedAfter(from, after, safeLimit);
        if (page.isEmpty()) {
            return new SyncPage(List.of(), from, after);
        }
        SupportTicket last = page.get(page.size() - 1);
        return new SyncPage(page.stream().map(views::summary).toList(), last.getUpdatedAt(), last.getId());
    }

    @Transactional(readOnly = true)
    public TicketView get(Long ticketId) {
        return views.withMessages(tickets.findById(ticketId)
                .orElseThrow(() -> new TicketNotFoundException("Reporte no encontrado")));
    }

    @Transactional
    public TicketView reply(Long ticketId, String actor, String body) {
        String agent = requireActor(actor);
        String text = SupportText.require(body, "El mensaje", SupportText.MESSAGE_MIN, SupportText.MAX);
        SupportTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new TicketNotFoundException("Reporte no encontrado"));
        OffsetDateTime now = OffsetDateTime.now(clock);
        ticket.onSupportMessage(agent, now);
        SupportTicket saved = tickets.save(ticket);
        tickets.addMessage(SupportMessage.fromSupport(ticketId, agent, text, now));
        log.info("Soporte respondio el ticket {} (agente {})", saved.code(), agent);
        return views.withMessages(saved);
    }

    @Transactional
    public TicketView update(Long ticketId, String actor, Change change) {
        String agent = requireActor(actor);
        SupportTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new TicketNotFoundException("Reporte no encontrado"));
        TicketStatus before = ticket.getStatus();
        ticket.applySupportChange(change.version(), change.status(), change.priority(), change.assignedTo(),
                change.resolutionSummary(), OffsetDateTime.now(clock));
        SupportTicket saved = tickets.save(ticket);
        log.info("Ticket {} actualizado por {}: estado {} → {}, prioridad {}", saved.code(), agent, before,
                saved.getStatus(), saved.getPriority());
        return views.withMessages(saved);
    }

    /** El portal debe decir que agente actua (X-Support-Actor): queda en el ticket y en el log. */
    static String requireActor(String actor) {
        String value = actor == null ? "" : actor.strip();
        if (value.isEmpty() || value.length() > MAX_ACTOR_LENGTH || !value.contains("@")) {
            throw new TicketValidationException("X-Support-Actor debe ser el correo del agente");
        }
        return value;
    }
}
