package cl.flashdrop.orders.application.service;

import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Quien participa de un pedido con un rol dado. Lo usa soporte para decidir quien puede reportar sobre un pedido.
 *
 * <p>Para el repartidor es mas estricto que ver el pedido: un pedido que solo vio en disponibles no le concierne.
 * Si lo tuvo asignado y lo solto o se lo anularon, puede reportar durante {@link #COURIER_GRACE} despues.</p>
 */
@Service
@RequiredArgsConstructor
public class OrderParticipation {

    static final Duration COURIER_GRACE = Duration.ofHours(24);

    private final ClientPort clientPort;
    private final CatalogPort catalogPort;
    private final DeliveryPort deliveryPort;
    private final DeliveryOperationRepositoryPort deliveryOperations;
    private final Clock clock;

    public boolean participates(Order order, UUID userId, Role role) {
        if (order == null || userId == null || role == null) return false;
        return switch (role) {
            case CLIENTE -> clientPort.findClientIdByUserId(userId)
                    .filter(clientId -> clientId.equals(order.getClientId())).isPresent();
            // Un pedido sin pagar solo existe para su cliente.
            case RESTAURANTE -> !order.getStatus().isPendingPayment()
                    && catalogPort.checkRestaurantMembership(userId, order.getRestaurantId());
            case REPARTIDOR -> deliveryPort.findDeliveryIdByUserId(userId)
                    .filter(deliveryId -> deliveryId.equals(order.getDeliveryId()) || hadItRecently(order, deliveryId))
                    .isPresent();
            case SOPORTE -> false;
        };
    }

    private boolean hadItRecently(Order order, UUID deliveryId) {
        OffsetDateTime since = OffsetDateTime.now(clock).minus(COURIER_GRACE);
        return deliveryOperations.findByOrderId(order.getId()).stream()
                .filter(op -> op.state() == DeliveryOperationState.SUCCEEDED)
                .filter(op -> deliveryId.equals(op.previousDeliveryId()))
                .map(DeliveryOperation::createdAt)
                .anyMatch(at -> at != null && at.isAfter(since));
    }
}
