package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.CancellationReason;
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

/**
 * Tareas programadas de F7: ningun pedido queda esperando para siempre.
 *
 * <p>Dos plazos independientes, ambos configurables por el administrador: el de la tienda para aceptar un pedido
 * pagado (empieza al aprobarse el pago) y el de espera de repartidor (empieza al quedar listo para retiro).</p>
 *
 * <p>Solo se avisa al cliente cuando se cancela (el pedido pasa a "Cancelado" con su motivo). La devolucion del
 * pago la hace {@link RefundService}. Los pedidos anteriores a cada plazo no lo tienen y nunca se cancelan solos.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnattendedOrderTimeoutJobs {

    static final int BATCH_SIZE = 200;

    private final OrderRepositoryPort orderRepository;
    private final UnattendedOrderCanceller canceller;
    private final Clock clock;

    /** Permite apagar el vencimiento de aceptacion sin desplegar codigo. */
    @Value("${flashdrop.orders.timeouts.store-response-enabled:true}")
    private boolean storeResponseEnabled = true;

    @Scheduled(fixedDelayString = "${flashdrop.orders.timeouts.store-response-delay-ms:60000}")
    public void cancelStoreResponseTimeouts() {
        if (storeResponseEnabled) {
            run(orderRepository.findStoreResponseOverdue(OffsetDateTime.now(clock), BATCH_SIZE),
                    CancellationReason.NO_STORE_RESPONSE);
        }
    }

    @Scheduled(fixedDelayString = "${flashdrop.orders.timeouts.courier-wait-delay-ms:60000}")
    public void cancelCourierWaitTimeouts() {
        run(orderRepository.findCourierWaitOverdue(OffsetDateTime.now(clock), BATCH_SIZE),
                CancellationReason.NO_COURIER);
    }

    /** @return cuantos pedidos se cancelaron. Cada uno en su transaccion: un fallo no frena a los demas. */
    int run(List<Order> overdue, CancellationReason reason) {
        int cancelled = 0;
        for (Order order : overdue) {
            try {
                if (canceller.cancel(order, reason)) {
                    cancelled++;
                }
            } catch (RuntimeException e) {
                log.error("No se pudo cancelar el pedido {} por {} ({}); se reintenta en el siguiente ciclo",
                        order.getId(), reason, e.toString());
            }
        }
        return cancelled;
    }
}
