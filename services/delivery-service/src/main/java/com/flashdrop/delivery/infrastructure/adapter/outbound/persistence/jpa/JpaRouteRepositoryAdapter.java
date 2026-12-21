package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.port.outbound.FailedDeliveryView;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.domain.exception.RouteAlreadyAssignedException;
import com.flashdrop.delivery.domain.exception.RouteNotPrecreatedException;
import com.flashdrop.delivery.domain.exception.RouteNotFoundException;
import com.flashdrop.delivery.domain.exception.RouteReleaseConflictException;
import com.flashdrop.delivery.domain.model.DeliveryRoute;
import com.flashdrop.delivery.domain.valueobjects.Distance;
import com.flashdrop.delivery.domain.valueobjects.EstimatedTime;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryRouteJpaEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
public class JpaRouteRepositoryAdapter implements RouteRepository {

    private static final Logger log = LoggerFactory.getLogger(JpaRouteRepositoryAdapter.class);
    private static final List<String> ACTIVE_SUPPORT_ROUTE_STATUSES = List.of(
            RouteStatus.ASSIGNED.getDbValue(),
            RouteStatus.RETIRAR_PEDIDO.getDbValue(),
            RouteStatus.EN_CAMINO.getDbValue()
    );
    private static final List<String> FAILED_SUPPORT_ROUTE_STATUSES = List.of(
            RouteStatus.CANCELADO.getDbValue(),
            RouteStatus.RECHAZADO.getDbValue()
    );

    private final JpaDeliveryRouteRepository jpaRepository;

    public JpaRouteRepositoryAdapter(JpaDeliveryRouteRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public int anonymizeDeliveryAddresses(List<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return 0;
        }
        return jpaRepository.anonymizeDeliveryAddresses(orderIds);
    }

    @Override
    @Transactional
    public int clearDeliveryPerson(Long deliveryPersonId) {
        return jpaRepository.clearDeliveryPerson(deliveryPersonId);
    }

    @Override
    public Map<Long, Long> countRoutesByDeliveryPersonIdsAndStatusSince(
            Collection<Long> deliveryPersonIds,
            RouteStatus status,
            Instant since) {
        if (deliveryPersonIds == null || deliveryPersonIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = jpaRepository.countByDeliveryPersonIdsAndStatusSince(
                deliveryPersonIds, status.getDbValue(), since);
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            Long deliveryPersonId = (Long) row[0];
            Long count = ((Number) row[1]).longValue();
            counts.put(deliveryPersonId, count);
        }
        return counts;
    }

    @Override
    public Map<Long, Long> findActiveOrderIdsByDeliveryPersonIds(Collection<Long> deliveryPersonIds) {
        if (deliveryPersonIds == null || deliveryPersonIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = jpaRepository.findOrderIdsByDeliveryPersonIdsAndStatuses(
                deliveryPersonIds, ACTIVE_SUPPORT_ROUTE_STATUSES);
        Map<Long, Long> activeOrders = new HashMap<>();
        for (Object[] row : rows) {
            Long deliveryPersonId = (Long) row[0];
            Long orderId = (Long) row[1];
            activeOrders.putIfAbsent(deliveryPersonId, orderId);
        }
        return activeOrders;
    }

    @Override
    public List<FailedDeliveryView> findRecentFailedDeliveries(Long deliveryPersonId, int limit) {
        if (deliveryPersonId == null || limit < 1) {
            return List.of();
        }
        List<DeliveryRouteJpaEntity> rows = jpaRepository.findRecentByDeliveryPersonIdAndStatuses(
                deliveryPersonId,
                FAILED_SUPPORT_ROUTE_STATUSES,
                PageRequest.of(0, limit));
        return rows.stream()
                .map(entity -> new FailedDeliveryView(
                        entity.getOrderId(),
                        entity.getUpdatedAt() != null ? entity.getUpdatedAt() : entity.getCreatedAt(),
                        entity.getStatus()))
                .toList();
    }

    @Override
    public Optional<DeliveryRoute> findById(Long id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<DeliveryRoute> findByOrderId(Long orderId) {
        return jpaRepository.findByOrderId(orderId).map(this::toDomain);
    }

    @Override
    public List<DeliveryRoute> findAll() {
        return jpaRepository.findAll().stream().map(this::toDomain).collect(Collectors.toList());
    }

    @Override
    public List<DeliveryRoute> findByDeliveryPersonId(Long deliveryPersonId) {
        return jpaRepository.findByDeliveryPersonId(deliveryPersonId)
                .stream().map(this::toDomain).collect(Collectors.toList());
    }

    @Override
    public DeliveryRoute save(DeliveryRoute route) {
        DeliveryRouteJpaEntity entity = toEntity(route);
        DeliveryRouteJpaEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    public boolean existsByOrderId(Long orderId) {
        return jpaRepository.findByOrderId(orderId).isPresent();
    }

    @Override
    public DeliveryRoute updateStatus(Long id, String status) {
        Optional<DeliveryRouteJpaEntity> optEntity = jpaRepository.findById(id);
        if (optEntity.isEmpty()) {
            return null;
        }
        DeliveryRouteJpaEntity entity = optEntity.get();
        entity.setStatus(status);
        entity.setUpdatedAt(Instant.now());
        DeliveryRouteJpaEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    /**
     * Plan §9.5 D8. Selects the row with {@code PESSIMISTIC_WRITE} so two
     * concurrent claim transactions serialise on the same row, then mutates
     * in-place + flushes inside the current persistence context. Throws:
     * <ul>
     *   <li>{@link RouteNotPrecreatedException} when no row exists for the
     *       given {@code orderId} (Orders has not published the route yet);</li>
     *   <li>{@link RouteAlreadyAssignedException} when the row exists but its
     *       {@code delivery_person_id} is already set;</li>
     *   <li>{@link RouteAlreadyAssignedException} also when the underlying
     *       {@code UNIQUE(order_id)} constraint (added in V5) fires — this is
     *       the defence-in-depth path called out in D8 that catches a race
     *       that slipped past the FOR UPDATE lock (e.g. lock_wait timeout,
     *       different isolation level, manual intervention).</li>
     * </ul>
     * The transition {@code PENDIENTE → ASSIGNED} is applied on the same
     * managed entity so the lock is released only after the UPDATE flushes
     * to the database.
     * <p>
     * {@code @Transactional} is required, not optional: the {@code FOR UPDATE}
     * lock only exists inside a transaction. Called from the claim use case
     * it joins that transaction ({@code REQUIRED}), so the batch still rolls
     * back as a whole; called on its own it owns its transaction and commits
     * the assignment by itself.
     */
    @Override
    @Transactional
    public DeliveryRoute assignDeliveryPerson(Long orderId, Long deliveryPersonId) {
        DeliveryRouteJpaEntity entity = jpaRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new RouteNotPrecreatedException(orderId));

        if (entity.getDeliveryPersonId() != null) {
            if (entity.getDeliveryPersonId().equals(deliveryPersonId)
                    && RouteStatus.fromDbValue(entity.getStatus()) == RouteStatus.ASSIGNED) {
                return toDomain(entity);
            }
            log.warn("Claim collision: orderId={} already assigned to deliveryPersonId={}; "
                            + "rejecting claim for deliveryPersonId={}",
                    orderId, entity.getDeliveryPersonId(), deliveryPersonId);
            throw new RouteAlreadyAssignedException(orderId);
        }

        entity.setDeliveryPersonId(deliveryPersonId);
        entity.setStatus(RouteStatus.ASSIGNED.getDbValue());
        entity.setUpdatedAt(Instant.now());
        try {
            DeliveryRouteJpaEntity saved = jpaRepository.save(entity);
            return toDomain(saved);
        } catch (DataIntegrityViolationException ex) {
            // V5 UNIQUE(order_id) fired — the row already has a delivery
            // assignment visible from another transaction. Convert to the
            // same 409-shaped exception as the in-process check above so
            // the API contract is uniform regardless of which path caught
            // the collision.
            log.warn("UNIQUE(order_id) violation on claim for orderId={}, deliveryPersonId={}: {}",
                    orderId, deliveryPersonId, ex.getMostSpecificCause().getMessage());
            throw new RouteAlreadyAssignedException(orderId);
        }
    }

    /**
     * Releases a claimed route only while it still belongs to the expected
     * courier and has not been picked up. The row lock makes the assignment
     * check and the clear atomic with a concurrent claim or cancellation.
     */
    @Override
    @Transactional
    public DeliveryRoute releaseDeliveryPerson(Long orderId, Long expectedDeliveryId) {
        if (expectedDeliveryId == null) {
            throw new IllegalArgumentException("expectedDeliveryId is required");
        }

        DeliveryRouteJpaEntity entity = jpaRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new RouteNotPrecreatedException(orderId));
        RouteStatus currentStatus = RouteStatus.fromDbValue(entity.getStatus());

        // A completed release is a successful no-op. Any other shape without
        // a courier is inconsistent and must not be silently overwritten.
        if (entity.getDeliveryPersonId() == null && currentStatus == RouteStatus.PENDIENTE) {
            return toDomain(entity);
        }
        if (!expectedDeliveryId.equals(entity.getDeliveryPersonId())
                || (currentStatus != RouteStatus.ASSIGNED
                && currentStatus != RouteStatus.RETIRAR_PEDIDO)) {
            throw new RouteReleaseConflictException(orderId);
        }

        entity.setDeliveryPersonId(null);
        entity.setStatus(RouteStatus.PENDIENTE.getDbValue());
        entity.setUpdatedAt(Instant.now());
        return toDomain(jpaRepository.save(entity));
    }

    /**
     * Closes an active route with an authorized cancellation state. Keeping
     * the courier id preserves who handled the route; the operation history
     * lives in orders-service.
     */
    @Override
    @Transactional
    public DeliveryRoute closeRoute(Long routeId, RouteStatus targetStatus) {
        if (targetStatus == null || !targetStatus.isCancellation()) {
            throw new IllegalArgumentException("targetStatus must be Cancelado or Rechazado");
        }

        DeliveryRouteJpaEntity entity = jpaRepository.findByIdForUpdate(routeId)
                .orElseThrow(() -> new RouteNotFoundException(routeId));
        RouteStatus currentStatus = RouteStatus.fromDbValue(entity.getStatus());

        if (currentStatus == targetStatus) {
            return toDomain(entity);
        }
        if (currentStatus != null && currentStatus.isTerminal()) {
            throw new RouteReleaseConflictException(routeId,
                    "terminal state is " + currentStatus.getDbValue());
        }

        entity.setStatus(targetStatus.getDbValue());
        entity.setUpdatedAt(Instant.now());
        return toDomain(jpaRepository.save(entity));
    }

    private DeliveryRoute toDomain(DeliveryRouteJpaEntity entity) {
        DeliveryRoute route = new DeliveryRoute(
                entity.getId(),
                entity.getOrderId(),
                entity.getDeliveryPersonId(),
                entity.getPickupAddress(),
                entity.getDeliveryAddress(),
                entity.getDistanceKm() != null ? Distance.of(entity.getDistanceKm()) : Distance.zero(),
                entity.getEstimatedMinutes() != null ? EstimatedTime.of(entity.getEstimatedMinutes()) : EstimatedTime.zero(),
                RouteStatus.fromDbValue(entity.getStatus()),
                entity.getCreatedAt()
        );
        route.setReceptionMode(entity.getReceptionMode());
        route.setCommune(entity.getCommune());
        route.setPickupCoordinates(entity.getPickupLatitude(), entity.getPickupLongitude());
        route.setClientUserId(entity.getClientUserId());
        route.setMerchantId(entity.getMerchantId());
        return route;
    }

    private DeliveryRouteJpaEntity toEntity(DeliveryRoute route) {
        DeliveryRouteJpaEntity entity = new DeliveryRouteJpaEntity(
                route.getId(),
                route.getOrderId(),
                route.getDeliveryPersonId(),
                route.getPickupAddress(),
                route.getDeliveryAddress(),
                route.getDistanceKm() != null ? route.getDistanceKm().value() : null,
                route.getEstimatedMinutes() != null ? route.getEstimatedMinutes().minutes() : null,
                route.getStatus() != null ? route.getStatus().getDbValue() : null,
                route.getCreatedAt() != null ? route.getCreatedAt() : Instant.now()
        );
        entity.setReceptionMode(route.getReceptionMode());
        entity.setCommune(route.getCommune());
        entity.setPickupLatitude(route.getPickupLatitude());
        entity.setPickupLongitude(route.getPickupLongitude());
        entity.setClientUserId(route.getClientUserId());
        entity.setMerchantId(route.getMerchantId());
        return entity;
    }
}
