package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryPersonBlockEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface JpaDeliveryPersonBlockEventRepository
        extends JpaRepository<DeliveryPersonBlockEventJpaEntity, Long> {

    Optional<DeliveryPersonBlockEventJpaEntity> findByDeliveryPersonIdAndActionAndIdempotencyKey(
            Long deliveryPersonId,
            String action,
            String idempotencyKey);

    Optional<DeliveryPersonBlockEventJpaEntity> findTopByDeliveryPersonIdAndActionOrderByCreatedAtDescIdDesc(
            Long deliveryPersonId,
            String action);
}
