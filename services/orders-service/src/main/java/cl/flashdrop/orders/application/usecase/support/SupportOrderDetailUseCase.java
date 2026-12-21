package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.application.OrderEnricher;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Detalle de un pedido para el agente de soporte: el pedido con local y cliente, su bitacora de reparto y sus
 * reembolsos. Nunca incluye el codigo de entrega.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupportOrderDetailUseCase {

    public record Detail(Order order, List<DeliveryOperation> deliveryEvents, List<Refund> refunds,
                         List<StatusChange> statusHistory) {
    }

    private final OrderRepositoryPort orders;
    private final OrderEnricher enricher;
    private final DeliveryOperationRepositoryPort deliveryOperations;
    private final RefundRepositoryPort refunds;
    private final OrderStatusHistoryPort statusHistory;

    public Detail execute(UUID orderId) {
        Order order = orders.findById(orderId).orElseThrow(() -> new TicketNotFoundException("Pedido no encontrado"));
        try {
            enricher.enrich(order);
        } catch (RuntimeException e) {
            // El agente igual necesita ver el pedido aunque catalog o delivery no respondan.
            log.warn("No se pudo enriquecer el pedido {} para soporte: {}", orderId, e.getMessage());
        }
        order.setDeliveryCode(null);
        return new Detail(order, deliveryOperations.findByOrderId(orderId), refunds.findByOrderId(orderId),
                statusHistory.findByOrderId(orderId));
    }
}
