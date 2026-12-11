package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportText;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Lo que el usuario hace con sus propios tickets desde la app: listar, ver y responder. */
@Service
@RequiredArgsConstructor
public class UserSupportTicketsUseCase {

    public static final int MAX_PAGE_SIZE = 50;

    private final SupportTicketRepositoryPort tickets;
    private final TicketViews views;
    private final SupportSettings settings;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<TicketView> list(UUID userId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        return tickets.findByReporter(userId, safePage, safeSize).stream().map(views::summary).toList();
    }

    @Transactional(readOnly = true)
    public TicketView get(UUID userId, Long ticketId) {
        return views.withMessages(owned(tickets.findById(ticketId), userId));
    }

    @Transactional
    public TicketView reply(UUID userId, Long ticketId, String body) {
        String text = SupportText.require(body, "El mensaje", SupportText.MESSAGE_MIN, SupportText.MAX);
        SupportTicket ticket = owned(tickets.findByIdForUpdate(ticketId), userId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (tickets.countUserMessagesSince(ticketId, now.minus(Duration.ofHours(1))) >= settings.maxMessagesPerHour()) {
            throw new TicketRateLimitException("Llegaste al limite de mensajes por hora en este reporte.");
        }
        ticket.onUserMessage(now, settings.reopenWindow());
        SupportTicket saved = tickets.save(ticket);
        tickets.addMessage(SupportMessage.fromUser(ticketId, String.valueOf(IdConverter.toLong(userId)), text, now));
        return views.withMessages(saved);
    }

    /** Ticket ajeno o inexistente: 404 en ambos casos. */
    private static SupportTicket owned(java.util.Optional<SupportTicket> ticket, UUID userId) {
        return ticket.filter(t -> t.isOwnedBy(userId))
                .orElseThrow(() -> new TicketNotFoundException("Reporte no encontrado"));
    }
}
