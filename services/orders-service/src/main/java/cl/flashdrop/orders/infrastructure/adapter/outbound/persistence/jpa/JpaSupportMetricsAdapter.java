package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.port.SupportMetricsPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
@Profile({"postgres", "default"})
public class JpaSupportMetricsAdapter implements SupportMetricsPort {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<Count> countPaidOrders(UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        List<Object[]> rows = entityManager.createQuery(
                        "SELECT o.status, o.cancelReason, COUNT(o) FROM OrderEntity o "
                                + "WHERE o.restaurantId = :restaurant AND o.createdAt >= :from AND o.createdAt < :to "
                                + "AND o.status <> :unpaid "
                                + "AND (o.status <> :cancelled OR EXISTS (SELECT 1 FROM PaymentEntity p "
                                + "WHERE p.orderId = o.id AND p.status = 'APROBADO')) "
                                + "GROUP BY o.status, o.cancelReason")
                .setParameter("restaurant", IdConverter.toLong(restaurantId))
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("unpaid", OrderStatus.PENDIENTE_PAGO.getValue())
                .setParameter("cancelled", OrderStatus.CANCELADO.getValue())
                .getResultList();
        return rows.stream().map(row -> new Count(OrderStatus.fromValue((String) row[0]), (String) row[1],
                ((Number) row[2]).longValue())).toList();
    }
}
