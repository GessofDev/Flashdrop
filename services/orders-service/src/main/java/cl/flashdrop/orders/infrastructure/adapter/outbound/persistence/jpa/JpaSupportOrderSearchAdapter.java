package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.domain.port.SupportOrderSearchPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Los filtros se arman con {@link Specification} y no con una consulta fija con parametros opcionales nulos: en
 * PostgreSQL un {@code :from IS NULL OR created_at >= :from} con fechas falla por el tipo del parametro nulo.
 */
@Repository
@Profile({"postgres", "default"})
@RequiredArgsConstructor
public class JpaSupportOrderSearchAdapter implements SupportOrderSearchPort {

    private final SpringDataOrderRepository orders;

    @Override
    @Transactional(readOnly = true)
    public Page search(Filter filter, int page, int size) {
        var result = orders.findAll(specification(filter), PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new Page(result.getContent().stream().map(JpaSupportOrderSearchAdapter::toRow).toList(),
                result.getTotalElements());
    }

    private static Specification<OrderEntity> specification(Filter f) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (f.orderId() != null) {
                all.add(cb.equal(root.get("id"), IdConverter.toLong(f.orderId())));
            }
            if (f.status() != null) {
                all.add(cb.equal(root.get("status"), f.status().getValue()));
            }
            if (f.from() != null) {
                all.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from()));
            }
            if (f.to() != null) {
                all.add(cb.lessThan(root.get("createdAt"), f.to()));
            }
            if (f.restaurantId() != null) {
                all.add(cb.equal(root.get("restaurantId"), IdConverter.toLong(f.restaurantId())));
            }
            if (f.courierId() != null) {
                all.add(cb.equal(root.get("deliveryId"), IdConverter.toLong(f.courierId())));
            }
            if (f.clientIds() != null) {
                List<Long> ids = f.clientIds().stream().map(IdConverter::toLong).toList();
                all.add(ids.isEmpty() ? cb.disjunction() : root.get("clientId").in(ids));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private static SupportOrderRow toRow(OrderEntity e) {
        return new SupportOrderRow(IdConverter.toUuid(e.getId()), OrderStatus.fromValue(e.getStatus()),
                e.getCreatedAt(), IdConverter.toUuid(e.getRestaurantId()), IdConverter.toUuid(e.getClientId()),
                e.getCommune(), e.getDeliveryId() == null ? null : IdConverter.toUuid(e.getDeliveryId()),
                e.getTotal(), e.getCancelReason(), e.getCancelReasonText());
    }
}
