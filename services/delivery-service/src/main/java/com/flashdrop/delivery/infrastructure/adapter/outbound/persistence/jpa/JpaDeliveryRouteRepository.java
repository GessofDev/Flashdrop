package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryRouteJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface JpaDeliveryRouteRepository extends JpaRepository<DeliveryRouteJpaEntity, Long> {

    Optional<DeliveryRouteJpaEntity> findByOrderId(Long orderId);

    List<DeliveryRouteJpaEntity> findByDeliveryPersonId(Long deliveryPersonId);

    /**
     * Plan §9.5 D8 — concurrency primitive for the claim flow. The
     * {@code PESSIMISTIC_WRITE} lock causes Hibernate to issue
     * {@code SELECT … FOR UPDATE} against PostgreSQL, which prevents two
     * concurrent claim transactions from both reading the same row with
     * {@code delivery_person_id = NULL} and both winning the update.
     *
     * <p>The UNIQUE constraint added in V5 is the safety net for the rare
     * case where two requests sneak past the lock (e.g. two separate JPA
     * persistence contexts operating on different transactions).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM DeliveryRouteJpaEntity r WHERE r.orderId = :orderId")
    Optional<DeliveryRouteJpaEntity> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    /**
     * Locks a route by its primary key for conditional state changes. The
     * release and close operations re-check the assignment and terminal state
     * while holding this lock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM DeliveryRouteJpaEntity r WHERE r.id = :id")
    Optional<DeliveryRouteJpaEntity> findByIdForUpdate(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DeliveryRouteJpaEntity r SET r.deliveryAddress = '', r.clientUserId = NULL "
            + "WHERE r.orderId IN :orderIds "
            + "AND ((r.deliveryAddress IS NOT NULL AND r.deliveryAddress <> '') OR r.clientUserId IS NOT NULL)")
    int anonymizeDeliveryAddresses(@Param("orderIds") List<Long> orderIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DeliveryRouteJpaEntity r SET r.deliveryPersonId = NULL WHERE r.deliveryPersonId = :deliveryPersonId")
    int clearDeliveryPerson(@Param("deliveryPersonId") Long deliveryPersonId);

    @Query("SELECT r.deliveryPersonId, COUNT(r) FROM DeliveryRouteJpaEntity r "
            + "WHERE r.deliveryPersonId IN :deliveryPersonIds "
            + "AND r.status = :status "
            + "AND r.updatedAt >= :since "
            + "GROUP BY r.deliveryPersonId")
    List<Object[]> countByDeliveryPersonIdsAndStatusSince(
            @Param("deliveryPersonIds") Collection<Long> deliveryPersonIds,
            @Param("status") String status,
            @Param("since") Instant since);

    @Query("SELECT r.deliveryPersonId, r.orderId FROM DeliveryRouteJpaEntity r "
            + "WHERE r.deliveryPersonId IN :deliveryPersonIds "
            + "AND r.status IN :statuses "
            + "ORDER BY r.updatedAt DESC, r.id DESC")
    List<Object[]> findOrderIdsByDeliveryPersonIdsAndStatuses(
            @Param("deliveryPersonIds") Collection<Long> deliveryPersonIds,
            @Param("statuses") Collection<String> statuses);

    @Query("SELECT r FROM DeliveryRouteJpaEntity r "
            + "WHERE r.deliveryPersonId = :deliveryPersonId "
            + "AND r.status IN :statuses "
            + "ORDER BY COALESCE(r.updatedAt, r.createdAt) DESC, r.id DESC")
    List<DeliveryRouteJpaEntity> findRecentByDeliveryPersonIdAndStatuses(
            @Param("deliveryPersonId") Long deliveryPersonId,
            @Param("statuses") Collection<String> statuses,
            Pageable pageable);
}
