package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportText;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.model.support.TicketPriority;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.SupportMessageEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.SupportTicketEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataSupportMessageRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataSupportTicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile({"postgres", "default"})
@RequiredArgsConstructor
public class JpaSupportTicketRepositoryAdapter implements SupportTicketRepositoryPort {

    private final SpringDataSupportTicketRepository tickets;
    private final SpringDataSupportMessageRepository messages;

    @Override
    @Transactional
    public SupportTicket save(SupportTicket t) {
        // Postgres guarda microsegundos: se trunca aqui para que el cursor del portal compare igual que la base.
        SupportTicketEntity entity = SupportTicketEntity.builder()
                .id(t.getId())
                .orderId(t.getOrderId() == null ? null : IdConverter.toLong(t.getOrderId()))
                .reporterUserId(IdConverter.toLong(t.getReporterUserId()))
                .reporterRole(t.getReporterRole().name())
                .category(t.getCategory().name())
                .description(t.getDescription())
                .status(t.getStatus().name())
                .priority(t.getPriority().name())
                .immediateRisk(t.isImmediateRisk())
                .assignedTo(t.getAssignedTo())
                .resolutionSummary(t.getResolutionSummary())
                .idempotencyKey(t.getIdempotencyKey())
                .lastUserMessageAt(micros(t.getLastUserMessageAt()))
                .lastSupportMessageAt(micros(t.getLastSupportMessageAt()))
                .createdAt(micros(t.getCreatedAt()))
                .updatedAt(micros(t.getUpdatedAt()))
                .resolvedAt(micros(t.getResolvedAt()))
                .closedAt(micros(t.getClosedAt()))
                .version(t.getId() == null ? 0 : t.getVersion() + 1)
                .build();
        if (t.getId() != null) {
            tickets.findById(t.getId()).ifPresent(old -> entity.setAnonymizedAt(old.getAnonymizedAt()));
        }
        return toDomain(tickets.saveAndFlush(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupportTicket> findById(Long id) {
        return id == null ? Optional.empty() : tickets.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional
    public Optional<SupportTicket> findByIdForUpdate(Long id) {
        return id == null ? Optional.empty() : tickets.findByIdForUpdate(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupportTicket> findByReporterAndIdempotencyKey(UUID reporterUserId, String idempotencyKey) {
        if (idempotencyKey == null) return Optional.empty();
        return tickets.findByReporterUserIdAndIdempotencyKey(IdConverter.toLong(reporterUserId), idempotencyKey)
                .map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SupportTicket> findActive(UUID reporterUserId, UUID orderId, TicketCategory category) {
        if (orderId == null) return Optional.empty();
        return tickets.findActive(IdConverter.toLong(reporterUserId), IdConverter.toLong(orderId), category.name())
                .map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicket> findByReporter(UUID reporterUserId, int page, int size) {
        return tickets.findByReporterUserIdOrderByCreatedAtDescIdDesc(IdConverter.toLong(reporterUserId),
                PageRequest.of(page, size)).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicket> findByOrderIds(java.util.Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return List.of();
        }
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).toList();
        return tickets.findByOrderIdInOrderByCreatedAtDescIdDesc(rawIds).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countCreatedSince(UUID reporterUserId, OffsetDateTime since) {
        return tickets.countByReporterUserIdAndCreatedAtAfter(IdConverter.toLong(reporterUserId), since);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicket> findUpdatedAfter(OffsetDateTime since, long afterId, int limit) {
        return tickets.findUpdatedAfter(micros(since), afterId, PageRequest.of(0, limit))
                .stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional
    public SupportMessage addMessage(SupportMessage m) {
        SupportMessageEntity saved = messages.save(SupportMessageEntity.builder()
                .ticketId(m.ticketId())
                .authorType(m.authorType().name())
                .author(m.author())
                .body(m.body())
                .createdAt(micros(m.createdAt()))
                .build());
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportMessage> findMessages(Long ticketId) {
        return messages.findByTicketIdOrderByIdAsc(ticketId).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countUserMessagesSince(Long ticketId, OffsetDateTime since) {
        return messages.countByTicketIdAndAuthorTypeAndCreatedAtAfter(ticketId,
                SupportMessage.AuthorType.USUARIO.name(), since);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupportTicket> findResolvedBefore(OffsetDateTime resolvedBefore, int limit) {
        return tickets.findResolvedBefore(resolvedBefore, PageRequest.of(0, limit))
                .stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional
    public int anonymizeByReporter(UUID reporterUserId, OffsetDateTime now) {
        Long userId = IdConverter.toLong(reporterUserId);
        int count = tickets.anonymizeByReporter(userId, SupportText.ANONYMIZED, micros(now));
        messages.anonymizeUserMessages(String.valueOf(userId), SupportText.ANONYMIZED);
        return count;
    }

    @Override
    @Transactional
    public int anonymizeClosedBefore(OffsetDateTime closedBefore, OffsetDateTime now) {
        List<Long> ids = tickets.findClosedNotAnonymizedBefore(closedBefore);
        if (ids.isEmpty()) return 0;
        messages.anonymizeByTicketIds(ids, SupportText.ANONYMIZED);
        return tickets.anonymizeIds(ids, SupportText.ANONYMIZED, micros(now));
    }

    private static OffsetDateTime micros(OffsetDateTime value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private SupportTicket toDomain(SupportTicketEntity e) {
        return SupportTicket.builder()
                .id(e.getId())
                .orderId(e.getOrderId() == null ? null : IdConverter.toUuid(e.getOrderId()))
                .reporterUserId(IdConverter.toUuid(e.getReporterUserId()))
                .reporterRole(Role.valueOf(e.getReporterRole()))
                .category(TicketCategory.valueOf(e.getCategory()))
                .description(e.getDescription())
                .status(TicketStatus.valueOf(e.getStatus()))
                .priority(TicketPriority.valueOf(e.getPriority()))
                .immediateRisk(e.isImmediateRisk())
                .assignedTo(e.getAssignedTo())
                .resolutionSummary(e.getResolutionSummary())
                .idempotencyKey(e.getIdempotencyKey())
                .lastUserMessageAt(e.getLastUserMessageAt())
                .lastSupportMessageAt(e.getLastSupportMessageAt())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .resolvedAt(e.getResolvedAt())
                .closedAt(e.getClosedAt())
                .version(e.getVersion())
                .build();
    }

    private SupportMessage toDomain(SupportMessageEntity e) {
        return new SupportMessage(e.getId(), e.getTicketId(), SupportMessage.AuthorType.valueOf(e.getAuthorType()),
                e.getAuthor(), e.getBody(), e.getCreatedAt());
    }
}
