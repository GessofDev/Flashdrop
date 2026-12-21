package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRecord;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRepository;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryPersonBlockEventJpaEntity;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class JpaDeliveryPersonBlockEventRepositoryAdapter implements DeliveryPersonBlockEventRepository {

    private final JpaDeliveryPersonBlockEventRepository jpaRepository;

    public JpaDeliveryPersonBlockEventRepositoryAdapter(JpaDeliveryPersonBlockEventRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Optional<DeliveryPersonBlockEventRecord> findByDeliveryPersonIdAndActionAndIdempotencyKey(
            Long deliveryPersonId,
            BlockAction action,
            String idempotencyKey) {
        return jpaRepository
                .findByDeliveryPersonIdAndActionAndIdempotencyKey(
                        deliveryPersonId,
                        action.name(),
                        idempotencyKey)
                .map(this::toRecord);
    }

    @Override
    public Optional<DeliveryPersonBlockEventRecord> findLatestByDeliveryPersonIdAndAction(
            Long deliveryPersonId,
            BlockAction action) {
        return jpaRepository
                .findTopByDeliveryPersonIdAndActionOrderByCreatedAtDescIdDesc(
                        deliveryPersonId,
                        action.name())
                .map(this::toRecord);
    }

    @Override
    public DeliveryPersonBlockEventRecord save(DeliveryPersonBlockEventRecord event) {
        DeliveryPersonBlockEventJpaEntity entity = new DeliveryPersonBlockEventJpaEntity(
                event.id(),
                event.deliveryPersonId(),
                event.action().name(),
                event.reason(),
                event.actor(),
                event.idempotencyKey(),
                event.createdAt() != null ? event.createdAt() : Instant.now());
        DeliveryPersonBlockEventJpaEntity saved = jpaRepository.save(entity);
        return toRecord(saved);
    }

    private DeliveryPersonBlockEventRecord toRecord(DeliveryPersonBlockEventJpaEntity entity) {
        return new DeliveryPersonBlockEventRecord(
                entity.getId(),
                entity.getDeliveryPersonId(),
                BlockAction.valueOf(entity.getAction()),
                entity.getReason(),
                entity.getActor(),
                entity.getIdempotencyKey(),
                entity.getCreatedAt());
    }
}
