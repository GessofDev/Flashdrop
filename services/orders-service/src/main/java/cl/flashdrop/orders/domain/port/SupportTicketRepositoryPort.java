package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de salida de las incidencias de soporte. */
public interface SupportTicketRepositoryPort {

    /**
     * Inserta o actualiza. Al actualizar incrementa la version. Si choca con un indice unico (ticket duplicado
     * por una carrera) lanza {@link org.springframework.dao.DataIntegrityViolationException}.
     */
    SupportTicket save(SupportTicket ticket);

    Optional<SupportTicket> findById(Long id);

    /** Bloquea la fila hasta el fin de la transaccion: dos agentes no se pisan. */
    Optional<SupportTicket> findByIdForUpdate(Long id);

    Optional<SupportTicket> findByReporterAndIdempotencyKey(UUID reporterUserId, String idempotencyKey);

    Optional<SupportTicket> findActive(UUID reporterUserId, UUID orderId, TicketCategory category);

    /** "Mis reportes", del mas nuevo al mas viejo. */
    List<SupportTicket> findByReporter(UUID reporterUserId, int page, int size);

    /**
     * Returns all support tickets linked to the given orders, newest first.
     */
    default List<SupportTicket> findByOrderIds(Collection<UUID> orderIds) {
        return List.of();
    }

    long countCreatedSince(UUID reporterUserId, OffsetDateTime since);

    /** Cursor del portal: tickets con (updated_at, id) mayor que (since, afterId), en ese orden. */
    List<SupportTicket> findUpdatedAfter(OffsetDateTime since, long afterId, int limit);

    SupportMessage addMessage(SupportMessage message);

    List<SupportMessage> findMessages(Long ticketId);

    long countUserMessagesSince(Long ticketId, OffsetDateTime since);

    /** Tickets resueltos antes de {@code resolvedBefore}: se cierran solos. */
    List<SupportTicket> findResolvedBefore(OffsetDateTime resolvedBefore, int limit);

    /** Ley 21.719: borra el texto que escribio esa persona (descripcion y sus mensajes). */
    int anonymizeByReporter(UUID reporterUserId, OffsetDateTime now);

    /** Retencion: borra el texto de los tickets cerrados antes de {@code closedBefore}. */
    int anonymizeClosedBefore(OffsetDateTime closedBefore, OffsetDateTime now);
}
