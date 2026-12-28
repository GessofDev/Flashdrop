package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository;

import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataOrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {
    List<OrderEntity> findByClientId(Long clientId);
    List<OrderEntity> findByRestaurantId(Long restaurantId);
    List<OrderEntity> findByRestaurantIdAndStatusNot(Long restaurantId, String status);
    List<OrderEntity> findByRestaurantIdAndStatusNotOrderByCreatedAtDesc(Long restaurantId, String status);
    List<OrderEntity> findByRestaurantIdAndStatusInOrderByCreatedAtDesc(Long restaurantId, Collection<String> statuses);
    List<OrderEntity> findByClientIdOrderByCreatedAtDesc(Long clientId);
    Optional<OrderEntity> findByClientIdAndIdempotencyKey(Long clientId, String idempotencyKey);
    List<OrderEntity> findByDeliveryId(Long deliveryId);
    List<OrderEntity> findByIdIn(Collection<Long> ids);

    long countByClientIdAndStatusNotIn(Long clientId, Collection<String> statuses);

    long countByRestaurantIdAndStatusNotIn(Long restaurantId, Collection<String> statuses);

    long countByDeliveryIdAndStatusNotIn(Long deliveryId, Collection<String> statuses);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.address = '' WHERE o.clientId = :clientId AND o.address <> ''")
    int anonymizeAddressesByClient(@Param("clientId") Long clientId);

    /**
     * Lee el pedido con bloqueo de fila ({@code SELECT ... FOR UPDATE}): serializa los intentos
     * de código simultáneos sobre el mismo pedido para que nunca se superen los permitidos.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.id = :id")
    Optional<OrderEntity> findByIdForUpdate(@Param("id") Long id);

    /**
     * Acepta el pedido: cambia de estado y registra la aceptacion por el comercio (F7).
     * La confirmacion del pago no utiliza esta operacion.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.status = :status, o.acceptedAt = :acceptedAt, o.courierDueAt = :courierDueAt "
            + "WHERE o.id = :id AND o.status = :expected")
    int acceptByStore(@Param("id") Long id, @Param("expected") String expected, @Param("status") String status,
                      @Param("acceptedAt") OffsetDateTime acceptedAt, @Param("courierDueAt") OffsetDateTime courierDueAt);

    /** Listo para retiro: queda fija la espera de repartidor; la hora de toma de la tienda se conserva (F7). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.status = :status, o.acceptedAt = COALESCE(o.acceptedAt, :now), "
            + "o.courierDueAt = :courierDueAt WHERE o.id = :id AND o.status = :expected")
    int markReadyForPickup(@Param("id") Long id, @Param("expected") String expected, @Param("status") String status,
                           @Param("now") OffsetDateTime now, @Param("courierDueAt") OffsetDateTime courierDueAt);

    @Query("SELECT o FROM OrderEntity o WHERE o.status = :status AND o.paymentExpiresAt IS NOT NULL "
            + "AND o.paymentExpiresAt <= :now ORDER BY o.paymentExpiresAt")
    List<OrderEntity> findPaymentOverdue(@Param("status") String status, @Param("now") OffsetDateTime now,
                                         Pageable pageable);

    @Query("SELECT o FROM OrderEntity o WHERE o.status IN :statuses AND o.deliveryId IS NULL "
            + "AND o.courierDueAt IS NOT NULL AND o.courierDueAt <= :now ORDER BY o.courierDueAt")
    List<OrderEntity> findCourierWaitOverdue(@Param("statuses") Collection<String> statuses,
                                            @Param("now") OffsetDateTime now, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.storeResponseDueAt = :due WHERE o.id = :id")
    int startStoreResponseWindow(@Param("id") Long id, @Param("due") OffsetDateTime due);

    @Query("SELECT o FROM OrderEntity o WHERE o.status = :status AND o.storeResponseDueAt IS NOT NULL "
            + "AND o.storeResponseDueAt <= :now ORDER BY o.storeResponseDueAt")
    List<OrderEntity> findStoreResponseOverdue(@Param("status") String status, @Param("now") OffsetDateTime now,
                                              Pageable pageable);

    /** Cancela solo si la tienda aun no respondio, tenga o no repartidor. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.status = :cancelled, o.cancelReason = :reason, o.cancelledAt = :now "
            + "WHERE o.id = :id AND o.status = :expected")
    int cancelStoreTimeout(@Param("id") Long id, @Param("expected") String expected,
                           @Param("cancelled") String cancelled, @Param("reason") String reason,
                           @Param("now") OffsetDateTime now);

    /** Cancela solo si sigue en el estado esperado y sin repartidor (F7). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.status = :cancelled, o.cancelReason = :reason, o.cancelledAt = :now "
            + "WHERE o.id = :id AND o.status = :expected AND o.deliveryId IS NULL")
    int cancelUnattended(@Param("id") Long id, @Param("expected") String expected, @Param("cancelled") String cancelled,
                         @Param("reason") String reason, @Param("now") OffsetDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.courierDueAt = :due WHERE o.id = :id")
    int resetCourierDeadline(@Param("id") Long id, @Param("due") OffsetDateTime due);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.status = :status WHERE o.id = :id AND o.status = :expected")
    int updateStatusIfCurrent(@Param("id") Long id, @Param("expected") String expected,
                              @Param("status") String status);

    /** Motivo del rechazo de la tienda; se escribe en la misma transaccion que cambia el estado. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.cancelReason = :reason, o.cancelReasonText = :text, o.cancelledAt = :now "
            + "WHERE o.id = :id")
    int recordRejectionReason(@Param("id") Long id, @Param("reason") String reason, @Param("text") String text,
                              @Param("now") OffsetDateTime now);

    /**
     * Asignación atómica: asigna el repartidor SOLO a los pedidos que siguen sin repartidor,
     * en una única sentencia. Devuelve cuántos pedidos se asignaron; si dos repartidores
     * compiten por el mismo pedido, la base de datos deja pasar solo a uno.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderEntity o SET o.deliveryId = :deliveryId WHERE o.id IN :ids AND o.deliveryId IS NULL")
    int claimUnassigned(@Param("deliveryId") Long deliveryId, @Param("ids") Collection<Long> ids);

    List<OrderEntity> findByRestaurantIdAndStatusAndDeliveryIdIsNullOrderByCreatedAtAsc(
            Long restaurantId, String status, Pageable pageable);

    List<OrderEntity> findByRestaurantIdAndStatusInAndCreatedAtBetween(
            Long restaurantId, Collection<String> statuses, OffsetDateTime from, OffsetDateTime to);

    List<OrderEntity> findByRestaurantIdAndCreatedAtBetweenOrderByCreatedAtDesc(
            Long restaurantId, OffsetDateTime from, OffsetDateTime to);

    @Query("SELECT DISTINCT o.clientId FROM OrderEntity o "
            + "WHERE o.restaurantId = :restaurantId AND o.createdAt < :before AND o.clientId IN :clientIds")
    List<Long> findDistinctClientIdsByRestaurantIdBefore(
            @Param("restaurantId") Long restaurantId,
            @Param("before") OffsetDateTime before,
            @Param("clientIds") Collection<Long> clientIds);

    @Query("SELECT COUNT(o) FROM OrderEntity o WHERE o.deliveryId = :deliveryId AND o.status IN :statuses")
    long countByDeliveryIdAndStatusIn(@Param("deliveryId") Long deliveryId, @Param("statuses") Collection<String> statuses);
}
