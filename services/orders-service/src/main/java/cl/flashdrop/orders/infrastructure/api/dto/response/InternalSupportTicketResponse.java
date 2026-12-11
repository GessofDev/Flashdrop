package cl.flashdrop.orders.infrastructure.api.dto.response;

import cl.flashdrop.orders.application.usecase.support.TicketView;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;

import java.time.OffsetDateTime;
import java.util.List;

/** Ticket completo para el portal de soporte (API interna). */
public record InternalSupportTicketResponse(
        Long id,
        String code,
        Long orderId,
        String orderCode,
        String orderStatus,
        Long reporterUserId,
        String reporterRole,
        String category,
        String status,
        String priority,
        boolean immediateRisk,
        String assignedTo,
        String description,
        String resolutionSummary,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime lastUserMessageAt,
        OffsetDateTime lastSupportMessageAt,
        OffsetDateTime resolvedAt,
        OffsetDateTime closedAt,
        long version,
        List<Message> messages) {

    public record Message(Long id, String authorType, String author, String body, OffsetDateTime createdAt) {
    }

    public record SyncPage(List<InternalSupportTicketResponse> tickets, OffsetDateTime nextSince, long nextAfterId) {
    }

    public static InternalSupportTicketResponse from(TicketView view) {
        SupportTicket t = view.ticket();
        TicketView.OrderSummary order = view.order();
        return new InternalSupportTicketResponse(
                t.getId(), t.code(),
                order == null ? null : order.id(),
                order == null ? null : order.code(),
                order == null ? null : order.status(),
                IdConverter.toLong(t.getReporterUserId()), t.getReporterRole().name(),
                t.getCategory().name(), t.getStatus().name(), t.getPriority().name(), t.isImmediateRisk(),
                t.getAssignedTo(), t.getDescription(), t.getResolutionSummary(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getLastUserMessageAt(), t.getLastSupportMessageAt(),
                t.getResolvedAt(), t.getClosedAt(), t.getVersion(),
                view.messages().stream()
                        .map(m -> new Message(m.id(), m.authorType().name(), m.author(), m.body(), m.createdAt()))
                        .toList());
    }
}
