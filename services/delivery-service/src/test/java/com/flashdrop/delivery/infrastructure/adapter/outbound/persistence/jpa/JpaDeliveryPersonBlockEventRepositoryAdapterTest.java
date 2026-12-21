package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRecord;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryPersonBlockEventJpaEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JpaDeliveryPersonBlockEventRepositoryAdapterTest {

    @Mock
    private JpaDeliveryPersonBlockEventRepository jpaRepository;

    @Test
    void findByDeliveryPersonIdAndActionAndIdempotencyKey_mapsEntity() {
        Instant now = Instant.parse("2026-04-15T12:00:00Z");
        DeliveryPersonBlockEventJpaEntity entity = new DeliveryPersonBlockEventJpaEntity(
                10L, 1L, "BLOCK", "Motivo valido", "soporte@flashdrop.cl", "idem-1", now);
        when(jpaRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, "BLOCK", "idem-1"))
                .thenReturn(Optional.of(entity));

        JpaDeliveryPersonBlockEventRepositoryAdapter adapter =
                new JpaDeliveryPersonBlockEventRepositoryAdapter(jpaRepository);

        Optional<DeliveryPersonBlockEventRecord> result =
                adapter.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1");

        assertThat(result).contains(new DeliveryPersonBlockEventRecord(
                10L, 1L, BlockAction.BLOCK, "Motivo valido", "soporte@flashdrop.cl", "idem-1", now));
    }

    @Test
    void findLatestByDeliveryPersonIdAndAction_mapsLatestEntity() {
        Instant now = Instant.parse("2026-04-15T12:00:00Z");
        DeliveryPersonBlockEventJpaEntity entity = new DeliveryPersonBlockEventJpaEntity(
                12L, 1L, "BLOCK", "Motivo reciente", "soporte@flashdrop.cl", "idem-2", now);
        when(jpaRepository.findTopByDeliveryPersonIdAndActionOrderByCreatedAtDescIdDesc(1L, "BLOCK"))
                .thenReturn(Optional.of(entity));

        JpaDeliveryPersonBlockEventRepositoryAdapter adapter =
                new JpaDeliveryPersonBlockEventRepositoryAdapter(jpaRepository);

        Optional<DeliveryPersonBlockEventRecord> result =
                adapter.findLatestByDeliveryPersonIdAndAction(1L, BlockAction.BLOCK);

        assertThat(result).contains(new DeliveryPersonBlockEventRecord(
                12L, 1L, BlockAction.BLOCK, "Motivo reciente", "soporte@flashdrop.cl", "idem-2", now));
    }

    @Test
    void save_persistsAndMapsBack() {
        Instant now = Instant.parse("2026-04-15T12:00:00Z");
        DeliveryPersonBlockEventRecord input = new DeliveryPersonBlockEventRecord(
                null, 1L, BlockAction.UNBLOCK, "Apelacion aprobada", "soporte@flashdrop.cl", "idem-3", now);
        DeliveryPersonBlockEventJpaEntity saved = new DeliveryPersonBlockEventJpaEntity(
                15L, 1L, "UNBLOCK", "Apelacion aprobada", "soporte@flashdrop.cl", "idem-3", now);
        when(jpaRepository.save(any(DeliveryPersonBlockEventJpaEntity.class))).thenReturn(saved);

        JpaDeliveryPersonBlockEventRepositoryAdapter adapter =
                new JpaDeliveryPersonBlockEventRepositoryAdapter(jpaRepository);

        DeliveryPersonBlockEventRecord result = adapter.save(input);

        assertThat(result.id()).isEqualTo(15L);
        assertThat(result.action()).isEqualTo(BlockAction.UNBLOCK);
    }
}
