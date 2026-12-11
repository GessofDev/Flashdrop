package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportTicket;

import java.util.List;

/** Ticket con su conversacion y el resumen del pedido, si tiene. */
public record TicketView(SupportTicket ticket, List<SupportMessage> messages, OrderSummary order) {

    /** Lo minimo del pedido para orientarse: el detalle completo se pide aparte. */
    public record OrderSummary(Long id, String code, String status) {
    }
}
