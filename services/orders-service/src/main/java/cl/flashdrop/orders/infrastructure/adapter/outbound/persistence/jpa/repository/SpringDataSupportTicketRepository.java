package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository;

import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.SupportTicketEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataSupportTicketRepository extends JpaRepository<SupportTicketEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM SupportTicketEntity t WHERE t.id = :id")
    Optional<SupportTicketEntity> findByIdForUpdate(@Param("id") Long id);

    Optional<SupportTicketEntity> findByReporterUserIdAndIdempotencyKey(Long reporterUserId, String idempotencyKey);

    @Query("SELECT t FROM SupportTicketEntity t WHERE t.reporterUserId = :reporter AND t.orderId = :orderId "
            + "AND t.category = :category AND t.status IN ('ABIERTO', 'EN_ATENCION', 'ESPERANDO_USUARIO')")
    Optional<SupportTicketEntity> findActive(@Param("reporter") Long reporter, @Param("orderId") Long orderId,
                                             @Param("category") String category);

    List<SupportTicketEntity> findByReporterUserIdOrderByCreatedAtDescIdDesc(Long reporterUserId, Pageable pageable);

    List<SupportTicketEntity> findByOrderIdInOrderByCreatedAtDescIdDesc(Collection<Long> orderIds);

    long countByReporterUserIdAndCreatedAtAfter(Long reporterUserId, OffsetDateTime since);

    @Query("SELECT t FROM SupportTicketEntity t WHERE t.updatedAt > :since "
            + "OR (t.updatedAt = :since AND t.id > :afterId) ORDER BY t.updatedAt, t.id")
    List<SupportTicketEntity> findUpdatedAfter(@Param("since") OffsetDateTime since, @Param("afterId") long afterId,
                                               Pageable pageable);

    @Query("SELECT t FROM SupportTicketEntity t WHERE t.status = 'RESUELTO' AND t.resolvedAt < :before ORDER BY t.id")
    List<SupportTicketEntity> findResolvedBefore(@Param("before") OffsetDateTime before, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SupportTicketEntity t SET t.description = :placeholder, t.anonymizedAt = :now, "
            + "t.updatedAt = :now, t.version = t.version + 1 "
            + "WHERE t.reporterUserId = :reporter AND t.anonymizedAt IS NULL")
    int anonymizeByReporter(@Param("reporter") Long reporter, @Param("placeholder") String placeholder,
                            @Param("now") OffsetDateTime now);

    @Query("SELECT t.id FROM SupportTicketEntity t WHERE t.status = 'CERRADO' AND t.closedAt < :before "
            + "AND t.anonymizedAt IS NULL")
    List<Long> findClosedNotAnonymizedBefore(@Param("before") OffsetDateTime before);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE SupportTicketEntity t SET t.description = :placeholder, t.resolutionSummary = NULL, "
            + "t.anonymizedAt = :now, t.version = t.version + 1 WHERE t.id IN :ids")
    int anonymizeIds(@Param("ids") List<Long> ids, @Param("placeholder") String placeholder,
                     @Param("now") OffsetDateTime now);
}
