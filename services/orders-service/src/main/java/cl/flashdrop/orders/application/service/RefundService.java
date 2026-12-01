package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.model.DeliveryOperationType;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.RefundReason;
import cl.flashdrop.orders.domain.model.RefundType;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentGatewayPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Devolucion total de los pagos de pedidos que se cerraron sin entrega.
 *
 * <p>No se engancha en cada via de cierre (rechazo, cancelacion del cliente, vencimientos, bloqueo del codigo,
 * anulacion tras el retiro, pago que llega tarde): busca los pagos aprobados de pedidos cancelados o rechazados que
 * aun no tienen devolucion. Asi ninguna via queda fuera y solo actua sobre cierres ya confirmados en la base.</p>
 *
 * <p>Primero registra la devolucion como pendiente y despues la pide a la pasarela. La llave de idempotencia y el
 * indice unico de la tabla impiden devolver dos veces.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    static final int BATCH_SIZE = 100;

    private final PaymentRepositoryPort paymentRepository;
    private final RefundRepositoryPort refundRepository;
    private final OrderRepositoryPort orderRepository;
    private final DeliveryOperationRepositoryPort deliveryOperationRepository;
    private final PaymentGatewayPort paymentGateway;
    private final Clock clock;

    @Value("${orders.refunds.enabled:true}")
    private boolean enabled = true;

    @Value("${orders.refunds.max-attempts:5}")
    private int maxAttempts = 5;

    @Value("${orders.refunds.retry-minutes:5}")
    private long retryMinutes = 5;

    @Scheduled(fixedDelayString = "${orders.refunds.delay-ms:60000}")
    public void run() {
        if (!enabled) {
            return;
        }
        openDue();
        processDue();
    }

    /** Registra una devolucion total pendiente por cada pago que la deba. */
    void openDue() {
        for (Payment payment : paymentRepository.findRefundDue(BATCH_SIZE)) {
            try {
                Order order = orderRepository.findById(payment.getOrderId()).orElse(null);
                if (order == null
                        || (order.getStatus() != OrderStatus.CANCELADO && order.getStatus() != OrderStatus.RECHAZADO)
                        || refundRepository.sumCommittedByPaymentId(payment.getId()).signum() != 0) {
                    continue;
                }
                refundRepository.save(Refund.open(payment, RefundType.TOTAL, payment.getAmount(), reasonFor(order),
                        BigDecimal.ZERO, "refund-p" + payment.getId(), OffsetDateTime.now(clock)));
                log.info("Pedido {}: devolucion total registrada", order.getId());
            } catch (RuntimeException e) {
                log.error("No se pudo registrar la devolucion del pago {}: {}", payment.getId(), e.toString());
            }
        }
    }

    /** Pide a la pasarela las devoluciones pendientes; las que fallan se reintentan con espera creciente. */
    void processDue() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        for (Refund refund : refundRepository.findRetryDue(now, maxAttempts, BATCH_SIZE)) {
            try {
                Payment payment = paymentRepository.findById(refund.getPaymentId())
                        .orElseThrow(() -> new IllegalStateException("Pago no encontrado"));
                refund.succeed(paymentGateway.refund(payment.getProviderTxId(), refund.getAmount(),
                        refund.getRefundKey()), now);
                refundRepository.save(refund);
                log.info("Pedido {}: devolucion {} completada", refund.getOrderId(), refund.getId());
            } catch (RuntimeException e) {
                refund.fail(e.toString(), now.plusMinutes(retryMinutes * (refund.getAttempts() + 1L)), now);
                refundRepository.save(refund);
                if (refund.getAttempts() >= maxAttempts) {
                    log.error("Pedido {}: la devolucion {} agoto sus {} intentos y requiere revision manual",
                            refund.getOrderId(), refund.getId(), maxAttempts);
                } else {
                    log.warn("Pedido {}: fallo la devolucion {}; se reintentara", refund.getOrderId(), refund.getId());
                }
            }
        }
    }

    private RefundReason reasonFor(Order order) {
        if (order.getStatus() == OrderStatus.RECHAZADO) {
            return RefundReason.RECHAZO;
        }
        CancellationReason cancellation = CancellationReason.fromCode(order.getCancelReason());
        if (cancellation == CancellationReason.NO_COURIER || cancellation == CancellationReason.NO_STORE_RESPONSE) {
            return RefundReason.VENCIMIENTO;
        }
        if (order.isDeliveryCodeLocked()) {
            return RefundReason.F18;
        }
        boolean afterPickup = deliveryOperationRepository.findByOrderId(order.getId()).stream()
                .anyMatch(op -> op.operationType() == DeliveryOperationType.CANCEL_AFTER_PICKUP
                        && op.state() == DeliveryOperationState.SUCCEEDED);
        return afterPickup ? RefundReason.F17 : RefundReason.CANCELACION;
    }
}
