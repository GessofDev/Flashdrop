package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Arma la vista de un ticket: mensajes y resumen del pedido (de la base de orders, sin llamar a otros servicios). */
@Component
@RequiredArgsConstructor
class TicketViews {

    private final SupportTicketRepositoryPort tickets;
    private final OrderRepositoryPort orders;

    TicketView withMessages(SupportTicket ticket) {
        return new TicketView(ticket, tickets.findMessages(ticket.getId()), orderOf(ticket));
    }

    TicketView summary(SupportTicket ticket) {
        return new TicketView(ticket, java.util.List.of(), orderOf(ticket));
    }

    private TicketView.OrderSummary orderOf(SupportTicket ticket) {
        if (ticket.getOrderId() == null) return null;
        return orders.findById(ticket.getOrderId())
                .map(order -> new TicketView.OrderSummary(IdConverter.toLong(order.getId()), order.code(),
                        order.getStatus().getValue()))
                .orElse(new TicketView.OrderSummary(IdConverter.toLong(ticket.getOrderId()), null, null));
    }
}
