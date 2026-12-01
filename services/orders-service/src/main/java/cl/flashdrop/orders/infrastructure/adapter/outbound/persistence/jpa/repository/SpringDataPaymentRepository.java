package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository;

import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataPaymentRepository extends JpaRepository<PaymentEntity, Long> {
    List<PaymentEntity> findByOrderIdOrderByIdDesc(Long orderId);

    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
            "SELECT p.* FROM payments p JOIN orders o ON o.id = p.order_id "
            + "WHERE p.status = 'APROBADO' AND p.auto_refund AND o.status IN ('Cancelado', 'Rechazado') "
            + "AND NOT EXISTS (SELECT 1 FROM refunds r WHERE r.payment_id = p.id) ORDER BY p.id LIMIT :limit")
    List<PaymentEntity> findRefundDue(@org.springframework.data.repository.query.Param("limit") int limit);

    Optional<PaymentEntity> findByProviderAndProviderTxId(String provider, String providerTxId);
}
