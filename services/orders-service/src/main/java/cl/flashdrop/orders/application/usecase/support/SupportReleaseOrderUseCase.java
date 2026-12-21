package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.application.usecase.ReleaseAssignedOrderUseCase;
import cl.flashdrop.orders.domain.exception.SupportConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.model.DeliveryOperationType;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.support.SupportText;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Soporte saca el pedido de un repartidor bloqueado. Lo llama delivery despues de marcar {@code active=false}, asi
 * que aqui NO se revisa {@code active}: solo que el pedido siga asignado a ese repartidor y sin retirar.
 *
 * <p>Es reintentable por diseno (acuerdo con delivery): un bloqueo repetido con {@code force=true} vuelve a llamar
 * aqui con la misma {@code Idempotency-Key} o con otra. El resultado depende del estado del pedido y de la
 * operacion, no solo de la clave: responder 200 por ver una clave repetida dejaria el pedido pegado al repartidor.</p>
 */
@Slf4j
@Service
public class SupportReleaseOrderUseCase {

    static final int MAX_ACTOR_LENGTH = 254;
    static final int MAX_KEY_LENGTH = 128;
    private static final Pattern ACTOR_EMAIL = Pattern.compile("^[^\\s\\p{Cntrl}@<>]+@[^\\s\\p{Cntrl}@<>]+\\.[^\\s\\p{Cntrl}@<>]+$");
    /** Un repartidor puede tomar el pedido desde que esta pagado, antes de que la tienda lo deje listo. */
    private static final Set<OrderStatus> RELEASABLE = EnumSet.of(
            OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO, OrderStatus.LISTO_PARA_RETIRO);
    /** El mismo valor que orders ya usa para un actor sin usuario (ver anonimizacion de cuentas). */
    private static final UUID NO_USER = new UUID(0L, 0L);

    public record Result(Order order, boolean alreadyReleased) {
    }

    private final OrderRepositoryPort orders;
    private final DeliveryPort delivery;
    private final DeliveryOperationRepositoryPort operations;
    private final ReleaseAssignedOrderUseCase release;
    private final TransactionOperations tx;
    private final Clock clock;

    @Autowired
    public SupportReleaseOrderUseCase(OrderRepositoryPort orders, DeliveryPort delivery,
                                      DeliveryOperationRepositoryPort operations,
                                      ReleaseAssignedOrderUseCase release,
                                      PlatformTransactionManager transactionManager, Clock clock) {
        this(orders, delivery, operations, release, new TransactionTemplate(transactionManager), clock);
    }

    SupportReleaseOrderUseCase(OrderRepositoryPort orders, DeliveryPort delivery,
                               DeliveryOperationRepositoryPort operations, ReleaseAssignedOrderUseCase release,
                               TransactionOperations tx, Clock clock) {
        this.orders = orders;
        this.delivery = delivery;
        this.operations = operations;
        this.release = release;
        this.tx = tx;
        this.clock = clock;
    }

    public Result execute(UUID orderId, UUID courierId, String actor, String idempotencyKey, String reason) {
        String agent = requireActor(actor);
        String key = requireKey(idempotencyKey);
        String text = SupportText.require(reason, "reason", 10, 500);

        Prepared prepared = tx.execute(status -> prepare(orderId, courierId, agent, key, text));
        if (prepared.operation() == null) {
            return new Result(prepared.order(), true);
        }

        DeliveryOperation op = prepared.operation();
        try {
            delivery.releaseRoute(orderId, courierId);
        } catch (ExternalServiceException e) {
            if (e.getStatus() != null && e.getStatus().is4xxClientError()) {
                release.finalizeFailed(op.id(), e.getStatus().name());
                if (e.getStatus() == HttpStatus.CONFLICT) {
                    throw new SupportConflictException("La ruta del pedido ya no esta asignada a ese repartidor");
                }
                throw e;
            }
            // Delivery no responde: la operacion queda pendiente y el proceso de recuperacion la completa.
            log.warn("Delivery no respondio al liberar el pedido {} (operacion {}): {}", orderId, op.id(), e.getMessage());
            throw new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Delivery no responde. La liberacion queda pendiente y se completa sola.", e);
        }

        release.finalizeSuccess(orderId, courierId, op.id());
        log.info("Pedido {} liberado del repartidor {} por soporte ({}, operacion {})", orderId, courierId, agent, op.id());
        return new Result(orders.findById(orderId).orElse(prepared.order()), false);
    }

    private record Prepared(Order order, DeliveryOperation operation) {
    }

    private Prepared prepare(UUID orderId, UUID courierId, String agent, String key, String reason) {
        Order order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new TicketNotFoundException("Pedido no encontrado"));
        var history = operations.findByOrderId(orderId);

        if (order.getDeliveryId() == null) {
            boolean alreadyReleased = history.stream().anyMatch(op -> op.operationType() == DeliveryOperationType.RELEASE
                    && op.state() == DeliveryOperationState.SUCCEEDED && courierId.equals(op.previousDeliveryId()));
            if (alreadyReleased) {
                return new Prepared(order, null);
            }
            throw new SupportConflictException("El pedido no esta asignado a ese repartidor");
        }
        if (!courierId.equals(order.getDeliveryId())) {
            throw new SupportConflictException("El pedido esta asignado a otro repartidor");
        }
        if (!RELEASABLE.contains(order.getStatus())) {
            throw new SupportConflictException("El pedido ya no se puede liberar: esta en " + order.getStatus().getValue());
        }

        OffsetDateTime now = OffsetDateTime.now(clock);

        // Una liberacion que ya quedo pendiente se retoma, con la clave que traiga este intento.
        var pending = history.stream().filter(op -> op.operationType() == DeliveryOperationType.RELEASE
                && op.state() == DeliveryOperationState.PENDING && courierId.equals(op.previousDeliveryId())).findFirst();
        if (pending.isPresent()) {
            return new Prepared(order, pending.get());
        }

        var sameKey = operations.findByOrderIdAndIdempotencyKey(orderId, key);
        if (sameKey.isPresent()) {
            DeliveryOperation previous = sameKey.get();
            if (previous.state() == DeliveryOperationState.FAILED && courierId.equals(previous.previousDeliveryId())) {
                return new Prepared(order, operations.save(previous.reopen(now)));
            }
            throw new SupportConflictException("La clave de idempotencia ya se uso para otra operacion de este pedido");
        }

        DeliveryOperation created = operations.create(DeliveryOperation.pendingBySupport(orderId, NO_USER, agent, key,
                reason, courierId, order.getStatus(), UUID.randomUUID().toString(), now));
        return new Prepared(order, created);
    }

    static String requireActor(String actor) {
        String value = actor == null ? "" : actor.strip().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.length() > MAX_ACTOR_LENGTH || !ACTOR_EMAIL.matcher(value).matches()) {
            throw new TicketValidationException("X-Support-Actor debe ser el correo del agente");
        }
        return value;
    }

    static String requireKey(String key) {
        String value = key == null ? "" : key.strip();
        if (value.isEmpty() || value.length() > MAX_KEY_LENGTH) {
            throw new TicketValidationException("Idempotency-Key es obligatoria y de hasta " + MAX_KEY_LENGTH + " caracteres");
        }
        return value;
    }
}
