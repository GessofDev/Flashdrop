package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/** Tarea periodica: cancela los pedidos cuyo plazo para pagar ya vencio. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentExpirationJob {

    static final int BATCH_SIZE = 200;

    private final OrderRepositoryPort orderRepository;
    private final PaymentExpirationService expirationService;
    private final Clock clock;

    /** Permite apagar el vencimiento sin desplegar codigo. */
    @Value("${flashdrop.orders.timeouts.payment-expiry-enabled:true}")
    private boolean enabled = true;

    @Scheduled(fixedDelayString = "${flashdrop.orders.timeouts.payment-expiry-delay-ms:60000}")
    public void expireUnpaidOrders() {
        if (enabled) {
            run(orderRepository.findPaymentOverdue(OffsetDateTime.now(clock), BATCH_SIZE));
        }
    }

    /** @return cuantos pedidos se cancelaron. Cada uno en su transaccion: un fallo no frena a los demas. */
    int run(List<Order> overdue) {
        int cancelled = 0;
        for (Order order : overdue) {
            try {
                if (expirationService.expire(order)) {
                    cancelled++;
                }
            } catch (RuntimeException e) {
                log.error("No se pudo vencer el pedido {} ({}); se reintenta en el siguiente ciclo",
                        order.getId(), e.toString());
            }
        }
        return cancelled;
    }
}
