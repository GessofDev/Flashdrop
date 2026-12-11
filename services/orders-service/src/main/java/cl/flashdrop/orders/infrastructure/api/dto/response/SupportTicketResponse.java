package cl.flashdrop.orders.infrastructure.api.dto.response;

import cl.flashdrop.orders.application.usecase.support.TicketView;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Ticket para la app. No incluye el agente asignado ni datos internos del portal. {@code messages} viene vacio
 * en el listado y completo en el detalle.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SupportTicketResponse(
        Long id,
        String code,
        Long orderId,
        String orderCode,
        String orderStatus,
        String category,
        String status,
        String description,
        String resolutionSummary,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime lastSupportMessageAt,
        List<Message> messages) {

    /** {@code fromSupport}: true si lo escribio soporte; la app no ve quien. */
    public record Message(Long id, boolean fromSupport, String body, OffsetDateTime createdAt) {
    }

    public static SupportTicketResponse from(TicketView view) {
        SupportTicket t = view.ticket();
        TicketView.OrderSummary order = view.order();
        return new SupportTicketResponse(
                t.getId(), t.code(),
                order == null ? null : order.id(),
                order == null ? null : order.code(),
                order == null ? null : order.status(),
                t.getCategory().name(), t.getStatus().name(), t.getDescription(), t.getResolutionSummary(),
                t.getCreatedAt(), t.getUpdatedAt(), t.getLastSupportMessageAt(),
                view.messages().stream()
                        .map(m -> new Message(m.id(), m.authorType() == SupportMessage.AuthorType.SOPORTE, m.body(),
                                m.createdAt()))
                        .toList());
    }
}
