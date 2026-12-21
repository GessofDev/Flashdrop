package cl.flashdrop.orders.application.usecase;

import java.util.List;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.application.service.OrderPolicyResolver;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.exception.StatusTransitionForbiddenException;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderPolicy;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.RoleTransitionPolicy;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.messaging.event.OrderStatusUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Caso de uso: Actualizar Estado de Pedido.
 *
 * Valida que el estado sea permitido y que la transición sea válida
 * antes de persistir y publicar el evento correspondiente.
 *
 * <p>PR-orders-status-authz (spec FR-4): además valida quién hace el cambio.
 * <ol>
 *   <li>Rol: alguno de los roles del usuario debe poder fijar el estado solicitado
 *       ({@link RoleTransitionPolicy}) — si no, 403.</li>
 *   <li>Ownership según el rol que concede el permiso:
 *     <ul>
 *       <li>Restaurante: el pedido debe ser de su restaurante, resuelto vía
 *           {@link CatalogPort#findRestaurantIdByUserId} — si no, 403 (cierra el IDOR del
 *           riesgo #15 del plan).</li>
 *       <li>Repartidor: el pedido debe estar asignado a él, resuelto vía
 *           {@link DeliveryPort#findDeliveryIdByUserId} — si no, 403 (acuerdo con
 *           delivery-service).</li>
 *     </ul></li>
 *   <li>Transición: el estado actual debe permitir pasar al solicitado
 *       ({@link Order#validateStatusTransition}) — si no, 409.</li>
 * </ol>
 * Ambos 403 se evalúan antes del 409; el rol va antes que el ownership porque es el que
 * indica qué ownership aplica (un usuario multirol actúa como Restaurante o como
 * Repartidor según el estado que fija).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UpdateOrderStatusUseCase {

    private final OrderRepositoryPort orderRepository;
    private final DeliveryPort deliveryPort;
    private final EventPublisherPort eventPublisher;
    private final CatalogPort catalogPort;
    private final ClientPort clientPort;
    private final OrderPolicyResolver policyResolver;
    private final Clock clock;
    private final OrderStatusHistoryPort statusHistory;

    @Value("${orders.rabbitmq.routing-key.order-status-updated:order.status.updated}")
    private String statusUpdatedRoutingKey;

    @Transactional
    public void execute(UUID orderId, String rawStatus, Set<Role> currentRoles, UUID currentUserId) {
        execute(orderId, rawStatus, currentRoles, currentUserId, null, null);
    }

    /**
     * Igual que la anterior, con el motivo que eligio la tienda al rechazar. El motivo es opcional para no romper las
     * APK instaladas; si viene, se valida. En cualquier otro cambio de estado se ignora.
     */
    @Transactional
    public void execute(UUID orderId, String rawStatus, Set<Role> currentRoles, UUID currentUserId,
                        String reasonCode, String reasonText) {
        OrderStatus newStatus;
        try {
            newStatus = OrderStatus.fromValue(rawStatus);
        } catch (IllegalArgumentException e) {
            throw new OrderDomainException("Estado no valido: " + rawStatus);
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderDomainException("Pedido no encontrado"));

        // Autorización por rol y ownership del restaurante
        Set<Role> grantingRoles = RoleTransitionPolicy.rolesAllowedToSet(currentRoles, newStatus);
        if (grantingRoles.isEmpty()) {
            throw new StatusTransitionForbiddenException(
                    "Tu rol no permite cambiar un pedido a '" + newStatus.getValue() + "'");
        }
        if (grantingRoles.contains(Role.RESTAURANTE)) {
            validateRestaurantOwnership(order, currentUserId);
        }
        if (grantingRoles.contains(Role.REPARTIDOR)) {
            validateDeliveryAssignment(order, currentUserId);
        }
        if (grantingRoles.contains(Role.CLIENTE)
                && clientPort.findClientIdByUserId(currentUserId)
                    .filter(order.getClientId()::equals).isEmpty()) {
            throw new StatusTransitionForbiddenException("No puedes cancelar pedidos de otro cliente");
        }

        // En modo SEGURO ENTREGADO solo se alcanza con el codigo de verificacion
        // (VerifyDeliveryCodeUseCase). En modo NORMAL el codigo es publico (000000), asi que
        // no se pierde seguridad al seguir aceptando PUT /status: la app actual sigue funcionando.
        if (newStatus == OrderStatus.ENTREGADO && order.isSecureReception()) {
            throw new OrderDomainException("Transicion de estado no permitida: la entrega se confirma "
                    + "con el codigo de verificacion (POST /api/orders/{id}/deliver)");
        }

        // Validar transición de estado según reglas de dominio
        order.validateStatusTransition(newStatus);

        // El cliente no puede cancelar un pedido que ya tiene repartidor (eso lo gestiona soporte). El restaurante si
        // puede rechazarlo aunque tenga repartidor: es su decision, y mas abajo se cierra la ruta del repartidor.
        if (newStatus == OrderStatus.CANCELADO && order.getDeliveryId() != null) {
            throw new OrderDomainException("Transicion de estado no permitida: pedido asignado a un repartidor; contacta a soporte");
        }

        // El motivo se valida antes de cambiar nada.
        CancellationReason reason = newStatus == OrderStatus.RECHAZADO ? storeReason(reasonCode, reasonText) : null;

        // Persistir el nuevo estado
        if (!persistStatus(order, newStatus)) {
            throw new OrderDomainException("Transicion de estado no permitida: el pedido cambio de estado. Actualiza e intenta nuevamente");
        }

        statusHistory.record(orderId, order.getStatus(), newStatus, actorOf(grantingRoles), OffsetDateTime.now(clock));

        if (reason != null) {
            orderRepository.recordRejectionReason(orderId, reason, trimToNull(reasonText), OffsetDateTime.now(clock));
        }

        if (newStatus == OrderStatus.RECHAZADO) {
            // Se cancela la ruta (y con ella la del repartidor, si ya la habia tomado). Si Delivery falla la excepcion
            // sube y se deshace el rechazo, para no dejar un pedido rechazado con su ruta abierta.
            deliveryPort.closeRoute(orderId, OrderStatus.RECHAZADO.getValue());
        } else if (newStatus != OrderStatus.CANCELADO) {
            // Sincronizar la ruta de entrega con el mismo estado
            deliveryPort.updateRouteStatusByOrder(orderId, newStatus.getValue());
        }

        // Publicar evento
        eventPublisher.publish(statusUpdatedRoutingKey, OrderStatusUpdatedEvent.builder()
                .orderId(orderId)
                .previousStatus(order.getStatus().getValue())
                .newStatus(newStatus.getValue())
                .build());

        log.info("Estado del pedido {} actualizado: {} -> {}", orderId,
                order.getStatus().getValue(), newStatus.getValue());
    }

    /**
     * Persiste el cambio de estado. Dos casos llevan datos de F7 en la misma sentencia:
     * <ul>
     *   <li>Dejar el pedido listo para retiro fija hasta cuando se espera un repartidor (la espera cuenta desde
     *       que el repartidor puede tomarlo, no desde la cocina).</li>
     *   <li>Aceptar un pedido pagado en "Nuevo pedido" registra la hora de toma por el comercio.</li>
     * </ul>
     */
    private boolean persistStatus(Order order, OrderStatus newStatus) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (newStatus == OrderStatus.LISTO_PARA_RETIRO) {
            OrderPolicy.Effective policy = policyResolver.effectiveFor(order.getRestaurantId());
            return orderRepository.markReadyForPickup(order.getId(), order.getStatus(), now,
                    now.plusMinutes(policy.courierWaitMinutes()));
        }
        if (order.getStatus() == OrderStatus.NUEVO_PEDIDO && newStatus == OrderStatus.PREPARANDO) {
            return orderRepository.acceptByStore(order.getId(), order.getStatus(), newStatus, now, null);
        }
        return orderRepository.updateStatusIfCurrent(order.getId(), order.getStatus(), newStatus);
    }

    /** Quien figura en el historial: el rol que concedio el permiso (soporte primero, como en la anulacion). */
    private static StatusActor actorOf(Set<Role> grantingRoles) {
        for (Role role : List.of(Role.SOPORTE, Role.RESTAURANTE, Role.REPARTIDOR, Role.CLIENTE)) {
            if (grantingRoles.contains(role)) {
                return StatusActor.from(role);
            }
        }
        throw new IllegalStateException("Sin rol que conceda el cambio");
    }

    private static CancellationReason storeReason(String reasonCode, String reasonText) {
        if (trimToNull(reasonCode) == null) {
            return null;
        }
        CancellationReason reason = CancellationReason.fromCode(reasonCode.trim());
        if (reason == null || !reason.isStoreReason()) {
            throw new OrderDomainException("El motivo de rechazo no es válido");
        }
        if (reason == CancellationReason.OTRO && trimToNull(reasonText) == null) {
            throw new OrderDomainException("Escribe el detalle del motivo");
        }
        return reason;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void validateRestaurantOwnership(Order order, UUID currentUserId) {
        if (!catalogPort.checkRestaurantMembership(currentUserId, order.getRestaurantId())) {
            throw new StatusTransitionForbiddenException("No puedes modificar pedidos de otro restaurante");
        }
    }

    /**
     * Acuerdo con delivery-service: el Repartidor solo puede cambiar el estado de los pedidos
     * asignados a él en el claim ({@code Order.deliveryId} == su {@code delivery.id}). Un
     * pedido sin repartidor asignado tampoco se puede retirar: primero hay que tomarlo.
     */
    private void validateDeliveryAssignment(Order order, UUID currentUserId) {
        UUID currentDeliveryId = deliveryPort.findDeliveryIdByUserId(currentUserId).orElse(null);
        if (currentDeliveryId == null || !currentDeliveryId.equals(order.getDeliveryId())) {
            throw new StatusTransitionForbiddenException("No puedes modificar pedidos asignados a otro repartidor");
        }
    }
}
