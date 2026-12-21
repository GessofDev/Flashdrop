package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.PagedResult;
import com.flashdrop.delivery.application.port.outbound.SupportDeliveryPersonView;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.model.DeliveryPerson;
import com.flashdrop.delivery.domain.valueobjects.VehicleType;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryPersonJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
public class JpaDeliveryPersonRepositoryAdapter implements DeliveryPersonRepository {

    private final JpaDeliveryPersonRepository jpaRepository;

    public JpaDeliveryPersonRepositoryAdapter(JpaDeliveryPersonRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Optional<DeliveryPerson> findById(Long id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<DeliveryPerson> findByUserId(String userId) {
        return jpaRepository.findByUserId(userId).map(this::toDomain);
    }

    @Override
    public List<DeliveryPerson> findAll() {
        return jpaRepository.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public boolean existsByUserId(String userId) {
        return jpaRepository.findByUserId(userId).isPresent();
    }

    @Override
    @Transactional
    public boolean deleteByUserId(String userId) {
        return jpaRepository.findByUserId(userId)
                .map(entity -> {
                    jpaRepository.delete(entity);
                    return true;
                })
                .orElse(false);
    }

    @Override
    public DeliveryPerson save(DeliveryPerson deliveryPerson) {
        DeliveryPersonJpaEntity entity = toEntity(deliveryPerson);
        DeliveryPersonJpaEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    public PagedResult<SupportDeliveryPersonView> findSupportPage(int page, int size) {
        Page<DeliveryPersonJpaEntity> result = jpaRepository.findAll(
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        List<SupportDeliveryPersonView> items = result.getContent().stream()
                .map(this::toSupportView)
                .toList();
        return new PagedResult<>(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Override
    public PagedResult<SupportDeliveryPersonView> findSupportPageByUserIds(
            Collection<String> userIds,
            int page,
            int size) {
        if (userIds == null || userIds.isEmpty()) {
            return new PagedResult<>(List.of(), page, size, 0L, 0);
        }
        Page<DeliveryPersonJpaEntity> result = jpaRepository.findByUserIdIn(
                userIds,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
        List<SupportDeliveryPersonView> items = result.getContent().stream()
                .map(this::toSupportView)
                .toList();
        return new PagedResult<>(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Override
    public Optional<SupportDeliveryPersonView> findSupportById(Long id) {
        return jpaRepository.findById(id).map(this::toSupportView);
    }

    @Override
    public Optional<SupportDeliveryPersonView> findSupportByIdForUpdate(Long id) {
        return jpaRepository.findByIdForUpdate(id).map(this::toSupportView);
    }

    @Override
    public void updateActive(Long id, boolean active) {
        DeliveryPersonJpaEntity entity = jpaRepository.findById(id)
                .orElseThrow(() -> new DeliveryPersonNotFoundException(id));
        entity.setActive(active);
        jpaRepository.save(entity);
    }

    private SupportDeliveryPersonView toSupportView(DeliveryPersonJpaEntity entity) {
        return new SupportDeliveryPersonView(
                entity.getId(),
                entity.getUserId(),
                Boolean.TRUE.equals(entity.getActive()));
    }

    private DeliveryPerson toDomain(DeliveryPersonJpaEntity entity) {
        return new DeliveryPerson(
                entity.getId(),
                entity.getUserId(),
                null,
                entity.getCreatedAt(),
                entity.getActive()
        );
    }

    private DeliveryPersonJpaEntity toEntity(DeliveryPerson person) {
        return new DeliveryPersonJpaEntity(
                person.getId(),
                person.getUserId(),
                person.getActive() != null ? person.getActive() : true,
                person.getCreatedAt() != null ? person.getCreatedAt() : Instant.now()
        );
    }
}
