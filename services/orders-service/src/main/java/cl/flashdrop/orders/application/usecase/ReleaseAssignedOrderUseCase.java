package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.application.service.OrderPolicyResolver;
import cl.flashdrop.orders.domain.exception.ForbiddenOperationException;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.model.DeliveryOperationType;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReleaseAssignedOrderUseCase {

    private final OrderRepositoryPort orderRepository;
    private final DeliveryPort deliveryPort;
    private final DeliveryOperationRepositoryPort deliveryOperationRepository;
    private final OrderPolicyResolver policyResolver;
    private final Clock clock;

    public void execute(UUID orderId, UUID userId, String reason, String correlationId) {
        UUID deliveryId = deliveryPort.findDeliveryIdByUserId(userId)
                .orElseThrow(() -> new OrderDomainException("El usuario no tiene perfil de repartidor"));

        DeliveryOperation operation = prepareRelease(orderId, userId, deliveryId, reason, correlationId);
        if (operation == null) {
            return;
        }

        try {
            deliveryPort.releaseRoute(orderId, deliveryId);
        } catch (ExternalServiceException e) {
            if (e.getStatus() != null && e.getStatus().is4xxClientError()) {
                finalizeFailed(operation.id(), e.getStatus().name());
            }
            throw e;
        }

        finalizeSuccess(orderId, deliveryId, operation.id());
    }

    @Transactional
    public DeliveryOperation prepareRelease(UUID orderId, UUID userId, UUID deliveryId, String reason, String correlationId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderDomainException("Pedido no encontrado"));

        if (order.getStatus() != OrderStatus.LISTO_PARA_RETIRO) {
            throw new OrderDomainException("Solo se pueden liberar pedidos en estado Listo para retiro");
        }

        if (order.getDeliveryId() == null) {
            List<DeliveryOperation> ops = deliveryOperationRepository.findByOrderId(orderId);
            boolean alreadyReleasedByCourier = ops.stream()
                    .anyMatch(op -> op.operationType() == DeliveryOperationType.RELEASE
                            && op.state() == DeliveryOperationState.SUCCEEDED
                            && deliveryId.equals(op.previousDeliveryId()));
            if (alreadyReleasedByCourier) {
                log.info("Pedido {} ya fue liberado previamente por repartidor {}. Idempotencia.", orderId, deliveryId);
                return null;
            }
            throw new OrderDomainException("El pedido no tiene repartidor asignado");
        }

        if (!deliveryId.equals(order.getDeliveryId())) {
            throw new ForbiddenOperationException("No puedes liberar un pedido asignado a otro repartidor");
        }

        DeliveryOperation pending = DeliveryOperation.pending(
                orderId,
                DeliveryOperationType.RELEASE,
                userId,
                Role.REPARTIDOR,
                reason,
                null,
                deliveryId,
                order.getStatus(),
                correlationId != null ? correlationId : UUID.randomUUID().toString(),
                OffsetDateTime.now()
        );

        return deliveryOperationRepository.create(pending);
    }

    @Transactional
    public void finalizeSuccess(UUID orderId, UUID expectedDeliveryId, Long operationId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new OrderDomainException("Pedido no encontrado"));

        // El proceso de recuperacion y un reintento de soporte pueden llegar aqui a la vez: el segundo ya no tiene
        // nada que cerrar, y no debe volver a soltar un pedido que otro repartidor pudo tomar entremedio.
        DeliveryOperation current = deliveryOperationRepository.findByIdForUpdate(operationId)
                .orElseThrow(() -> new IllegalStateException("Operacion no encontrada: " + operationId));
        if (current.state() != DeliveryOperationState.PENDING) {
            log.info("Liberacion {} del pedido {} ya estaba cerrada ({}); nada que hacer", operationId, orderId,
                    current.state());
            return;
        }

        if (expectedDeliveryId.equals(order.getDeliveryId())) {
            order.setDeliveryId(null);
            orderRepository.save(order);
            // El pedido vuelve a la bolsa: si ya tenia plazo de espera (F7), se espera un repartidor otra vez desde
            // ahora; si no, quedaria vencido de inmediato. Los pedidos anteriores a F7 no tienen plazo y no lo reciben.
            if (order.getCourierDueAt() != null) {
                orderRepository.resetCourierDeadline(orderId, OffsetDateTime.now(clock)
                        .plusMinutes(policyResolver.effectiveFor(order.getRestaurantId()).courierWaitMinutes()));
            }
        }

        DeliveryOperation succeeded = current.succeed(null, order.getStatus(), OffsetDateTime.now());
        deliveryOperationRepository.save(succeeded);
        log.info("Liberacion completada para pedido {} y operacion {}", orderId, operationId);
    }

    @Transactional
    public void finalizeFailed(Long operationId, String failureCode) {
        DeliveryOperation op = deliveryOperationRepository.findByIdForUpdate(operationId)
                .orElseThrow(() -> new IllegalStateException("Operacion no encontrada: " + operationId));

        if (op.state() != DeliveryOperationState.PENDING) {
            log.info("Liberacion {} ya estaba cerrada ({}); no se marca como fallida", operationId, op.state());
            return;
        }
        DeliveryOperation failed = op.fail(failureCode, OffsetDateTime.now());
        deliveryOperationRepository.save(failed);
        log.warn("Operacion de liberacion {} marcada como FAILED con codigo {}", operationId, failureCode);
    }
}
