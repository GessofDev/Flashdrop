package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentStatus;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import cl.flashdrop.orders.infrastructure.messaging.event.OrderStatusUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Cancela un pedido que el cliente no pago a tiempo. Un pedido sin pagar no tiene ruta de entrega ni cobro
 * que devolver: solo pasa a "Cancelado" con su motivo y deja vencidos sus intentos de pago pendientes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentExpirationService {

    private final OrderRepositoryPort orderRepository;
    private final PaymentRepositoryPort paymentRepository;
    private final EventPublisherPort eventPublisher;
    private final Clock clock;
    private final OrderStatusHistoryPort statusHistory;

    @Value("${orders.rabbitmq.routing-key.order-status-updated:order.status.updated}")
    private String statusUpdatedRoutingKey;

    /** @return {@code true} si se cancelo; {@code false} si el pedido se pago o cambio de estado antes. */
    @Transactional
    public boolean expire(Order order) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        // Una sola sentencia condicional: si el pago llega en este mismo instante, solo uno de los dos gana.
        boolean cancelled = orderRepository.cancelUnattended(
                order.getId(), OrderStatus.PENDIENTE_PAGO, CancellationReason.PAGO_VENCIDO, now);
        if (!cancelled) {
            log.info("Pedido {} ya no esta pendiente de pago: no se vence", order.getId());
            return false;
        }
        statusHistory.record(order.getId(), OrderStatus.PENDIENTE_PAGO, OrderStatus.CANCELADO, StatusActor.SISTEMA, now);
        paymentRepository.findByOrderId(order.getId()).stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.PENDIENTE)
                .forEach(payment -> {
                    payment.expire("EXPIRED", now);
                    paymentRepository.save(payment);
                });
        eventPublisher.publish(statusUpdatedRoutingKey, OrderStatusUpdatedEvent.builder()
                .orderId(order.getId())
                .previousStatus(OrderStatus.PENDIENTE_PAGO.getValue())
                .newStatus(OrderStatus.CANCELADO.getValue())
                .reason(CancellationReason.PAGO_VENCIDO.name())
                .build());
        log.info("Pedido {} cancelado: venció el plazo para pagar", order.getId());
        return true;
    }
}
