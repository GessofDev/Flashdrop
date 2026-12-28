package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderStatusHistoryEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderStatusHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
@Profile({"postgres", "default"})
@RequiredArgsConstructor
public class JpaOrderStatusHistoryAdapter implements OrderStatusHistoryPort {

    private final SpringDataOrderStatusHistoryRepository repository;

    /** Se une a la transaccion del cambio de estado: si esa se deshace, el registro tambien. */
    @Override
    @Transactional
    public void record(UUID orderId, OrderStatus previous, OrderStatus status, StatusActor actor, OffsetDateTime at) {
        repository.save(OrderStatusHistoryEntity.builder()
                .orderId(IdConverter.toLong(orderId))
                .previousStatus(previous == null ? null : previous.getValue())
                .status(status.getValue())
                .actorRole(actor.name())
                .createdAt(at)
                .build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<StatusChange> findByOrderId(UUID orderId) {
        return repository.findByOrderIdOrderByIdAsc(IdConverter.toLong(orderId)).stream()
                .map(row -> new StatusChange(
                        row.getPreviousStatus() == null ? null : OrderStatus.fromValue(row.getPreviousStatus()),
                        OrderStatus.fromValue(row.getStatus()),
                        StatusActor.valueOf(row.getActorRole()),
                        row.getCreatedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<StatusChange>> findByOrderIds(Collection<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).toList();
        Map<UUID, List<StatusChange>> grouped = new LinkedHashMap<>();
        for (OrderStatusHistoryEntity row : repository.findByOrderIdInOrderByOrderIdAscIdAsc(rawIds)) {
            UUID orderId = IdConverter.toUuid(row.getOrderId());
            grouped.computeIfAbsent(orderId, id -> new ArrayList<>()).add(new StatusChange(
                    row.getPreviousStatus() == null ? null : OrderStatus.fromValue(row.getPreviousStatus()),
                    OrderStatus.fromValue(row.getStatus()),
                    StatusActor.valueOf(row.getActorRole()),
                    row.getCreatedAt()));
        }
        return grouped;
    }
}
