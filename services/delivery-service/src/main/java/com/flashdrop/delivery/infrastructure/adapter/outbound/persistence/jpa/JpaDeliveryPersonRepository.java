package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryPersonJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;

@Repository
public interface JpaDeliveryPersonRepository extends JpaRepository<DeliveryPersonJpaEntity, Long> {

    Optional<DeliveryPersonJpaEntity> findByUserId(String userId);

    Page<DeliveryPersonJpaEntity> findByUserIdIn(Collection<String> userIds, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DeliveryPersonJpaEntity d WHERE d.id = :id")
    Optional<DeliveryPersonJpaEntity> findByIdForUpdate(@Param("id") Long id);
}
