package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.domain.exception.RouteAlreadyAssignedException;
import com.flashdrop.delivery.domain.exception.RouteNotPrecreatedException;
import com.flashdrop.delivery.domain.exception.RouteReleaseConflictException;
import com.flashdrop.delivery.domain.model.DeliveryRoute;
import com.flashdrop.delivery.domain.valueobjects.Distance;
import com.flashdrop.delivery.domain.valueobjects.EstimatedTime;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryRouteJpaEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JpaRouteRepositoryAdapterTest {

    @Mock
    private JpaDeliveryRouteRepository jpaRepository;

    @Nested
    @DisplayName("RouteRepository interface implementation")
    class RouteRepositoryInterface {

        @Test
        @DisplayName("TC1: JpaRouteRepositoryAdapter implements RouteRepository")
        void implementsRouteRepository() {
            RouteRepository adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            assertThat(adapter).isNotNull();
        }
    }

    @Nested
    @DisplayName("findById mapping")
    class FindByIdMapping {

        @Test
        @DisplayName("TC2: maps entity to DeliveryRoute domain model with all fields")
        void mapsAllFieldsCorrectly() {
            DeliveryRouteJpaEntity entity = new DeliveryRouteJpaEntity(
                    1L, 101L, "Pickup St", "Delivery St",
                    new java.math.BigDecimal("5.5"), 30,
                    "Pendiente", Instant.parse("2024-07-29T10:00:00Z")
            );
            when(jpaRepository.findById(1L)).thenReturn(Optional.of(entity));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            Optional<DeliveryRoute> result = adapter.findById(1L);

            assertThat(result).isPresent();
            assertThat(result.get().getId()).isEqualTo(1L);
            assertThat(result.get().getOrderId()).isEqualTo(101L);
            assertThat(result.get().getPickupAddress()).isEqualTo("Pickup St");
            assertThat(result.get().getDeliveryAddress()).isEqualTo("Delivery St");
            assertThat(result.get().getDistanceKm().value()).isEqualByComparingTo(new java.math.BigDecimal("5.5"));
            assertThat(result.get().getEstimatedMinutes().minutes()).isEqualTo(30);
            assertThat(result.get().getStatus()).isEqualTo(RouteStatus.PENDIENTE);
            assertThat(result.get().getCreatedAt()).isEqualTo(Instant.parse("2024-07-29T10:00:00Z"));
            assertThat(result.get().getMerchantId()).isNull();
        }

        @Test
        @DisplayName("maps merchantId when present on entity")
        void mapsMerchantIdWhenPresent() {
            DeliveryRouteJpaEntity entity = new DeliveryRouteJpaEntity(
                    2L, 102L, "Pickup St", "Delivery St",
                    new java.math.BigDecimal("5.5"), 30,
                    "Pendiente", Instant.parse("2024-07-29T10:00:00Z")
            );
            entity.setMerchantId(88L);
            when(jpaRepository.findById(2L)).thenReturn(Optional.of(entity));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            Optional<DeliveryRoute> result = adapter.findById(2L);

            assertThat(result).isPresent();
            assertThat(result.get().getMerchantId()).isEqualTo(88L);
        }

        @Test
        @DisplayName("TC3: returns empty when entity not found")
        void returnsEmptyWhenNotFound() {
            when(jpaRepository.findById(999L)).thenReturn(Optional.empty());

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            Optional<DeliveryRoute> result = adapter.findById(999L);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByOrderId mapping")
    class FindByOrderIdMapping {

        @Test
        @DisplayName("TC4: maps entity to DeliveryRoute from orderId query")
        void mapsEntityFromOrderId() {
            DeliveryRouteJpaEntity entity = new DeliveryRouteJpaEntity(
                    5L, 202L, "Pickup", "Delivery",
                    new java.math.BigDecimal("2.0"), 15,
                    "Listo para retiro", Instant.now()
            );
            when(jpaRepository.findByOrderId(202L)).thenReturn(Optional.of(entity));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            Optional<DeliveryRoute> result = adapter.findByOrderId(202L);

            assertThat(result).isPresent();
            assertThat(result.get().getOrderId()).isEqualTo(202L);
        }
    }

    @Nested
    @DisplayName("findByDeliveryPersonId mapping")
    class FindByDeliveryPersonIdMapping {

        @Test
        @DisplayName("TC10: delegates to Spring Data and maps deliveryPersonId back to domain")
        void delegatesAndMapsDeliveryPersonId() {
            DeliveryRouteJpaEntity e1 = new DeliveryRouteJpaEntity(
                    1L, 101L, 7L, "Pickup1", "Delivery1",
                    new java.math.BigDecimal("3.0"), 15,
                    "Pendiente", Instant.now());
            DeliveryRouteJpaEntity e2 = new DeliveryRouteJpaEntity(
                    2L, 102L, 7L, "Pickup2", "Delivery2",
                    new java.math.BigDecimal("4.0"), 25,
                    "En camino", Instant.now());
            when(jpaRepository.findByDeliveryPersonId(7L)).thenReturn(List.of(e1, e2));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            List<DeliveryRoute> result = adapter.findByDeliveryPersonId(7L);

            verify(jpaRepository, times(1)).findByDeliveryPersonId(7L);
            assertThat(result).hasSize(2);
            assertThat(result).allMatch(r -> r.getDeliveryPersonId() != null && r.getDeliveryPersonId() == 7L);
            assertThat(result.get(0).getOrderId()).isEqualTo(101L);
            assertThat(result.get(1).getOrderId()).isEqualTo(102L);
        }

        @Test
        @DisplayName("TC11: returns empty list when no routes for the courier")
        void returnsEmptyWhenNoRoutesForCourier() {
            when(jpaRepository.findByDeliveryPersonId(99L)).thenReturn(List.of());

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            List<DeliveryRoute> result = adapter.findByDeliveryPersonId(99L);

            verify(jpaRepository, times(1)).findByDeliveryPersonId(99L);
            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findAll mapping")
    class FindAllMapping {

        @Test
        @DisplayName("TC5: maps multiple entities to DeliveryRoute list")
        void mapsMultipleEntities() {
            List<DeliveryRouteJpaEntity> entities = List.of(
                    new DeliveryRouteJpaEntity(1L, 101L, "A", "B", new java.math.BigDecimal("1"), 10, "Pendiente", Instant.now()),
                    new DeliveryRouteJpaEntity(2L, 102L, "C", "D", new java.math.BigDecimal("2"), 20, "En camino", Instant.now())
            );
            when(jpaRepository.findAll()).thenReturn(entities);

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            List<DeliveryRoute> result = adapter.findAll();

            assertThat(result).hasSize(2);
            assertThat(result.get(0).getOrderId()).isEqualTo(101L);
            assertThat(result.get(1).getOrderId()).isEqualTo(102L);
        }
    }

    @Nested
    @DisplayName("save mapping")
    class SaveMapping {

        @Test
        @DisplayName("TC6: maps domain model to entity and saves")
        void mapsAndSavesCorrectly() {
            DeliveryRoute route = new DeliveryRoute(
                    null, 301L, "Pickup", "Delivery",
                    Distance.of(java.math.BigDecimal.valueOf(3.5)), EstimatedTime.of(20),
                    RouteStatus.PENDIENTE, Instant.now()
            );
            DeliveryRouteJpaEntity savedEntity = new DeliveryRouteJpaEntity(
                    10L, 301L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.5"), 20,
                    "Pendiente", Instant.now()
            );
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class))).thenReturn(savedEntity);

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.save(route);

            assertThat(result.getId()).isEqualTo(10L);
            assertThat(result.getOrderId()).isEqualTo(301L);
            verify(jpaRepository, times(1)).save(any(DeliveryRouteJpaEntity.class));
        }
    }

    @Nested
    @DisplayName("existsByOrderId")
    class ExistsByOrderId {

        @Test
        @DisplayName("TC7: returns true when orderId exists")
        void returnsTrueWhenExists() {
            when(jpaRepository.findByOrderId(401L)).thenReturn(Optional.of(
                    new DeliveryRouteJpaEntity(1L, 401L, "A", "B", null, null, "Pendiente", Instant.now())
            ));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            assertThat(adapter.existsByOrderId(401L)).isTrue();
        }

        @Test
        @DisplayName("TC8: returns false when orderId does not exist")
        void returnsFalseWhenNotExists() {
            when(jpaRepository.findByOrderId(999L)).thenReturn(Optional.empty());

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            assertThat(adapter.existsByOrderId(999L)).isFalse();
        }
    }

    @Nested
    @DisplayName("updateStatus mapping")
    class UpdateStatusMapping {

        @Test
        @DisplayName("TC9: updates status and returns updated DeliveryRoute")
        void updatesStatusCorrectly() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    7L, 501L, "Pickup", "Delivery",
                    new java.math.BigDecimal("1.0"), 5,
                    "Pendiente", Instant.now()
            );
            DeliveryRouteJpaEntity updated = new DeliveryRouteJpaEntity(
                    7L, 501L, "Pickup", "Delivery",
                    new java.math.BigDecimal("1.0"), 5,
                    "Entregado", Instant.now()
            );
            when(jpaRepository.findById(7L)).thenReturn(Optional.of(existing));
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class))).thenReturn(updated);

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.updateStatus(7L, "Entregado");

            assertThat(result.getStatus()).isEqualTo(RouteStatus.ENTREGADO);
        }
    }

    @Nested
    @DisplayName("assignDeliveryPerson — plan §9.5 D8")
    class AssignDeliveryPerson {

        @Test
        void assign_sameCourierRetriesAssignedRoute_returnsWithoutWritingAgain() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(1L, 605L, 7L,
                    "Pickup", "Delivery", java.math.BigDecimal.ONE, 20, "Asignado", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(605L)).thenReturn(Optional.of(existing));

            DeliveryRoute result = new JpaRouteRepositoryAdapter(jpaRepository).assignDeliveryPerson(605L, 7L);

            assertThat(result.getDeliveryPersonId()).isEqualTo(7L);
            verify(jpaRepository, never()).save(any());
        }

        @Test
        void assign_sameCourierRetriesTerminalRoute_doesNotReopenIt() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(1L, 606L, 7L,
                    "Pickup", "Delivery", java.math.BigDecimal.ONE, 20, "Entregado", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(606L)).thenReturn(Optional.of(existing));

            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> new JpaRouteRepositoryAdapter(jpaRepository).assignDeliveryPerson(606L, 7L))
                    .isInstanceOf(RouteAlreadyAssignedException.class);
            verify(jpaRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC12: row not pre-created → RouteNotPrecreatedException")
        void notPreCreated_throwsRouteNotPrecreated() {
            when(jpaRepository.findByOrderIdForUpdate(601L)).thenReturn(Optional.empty());

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> adapter.assignDeliveryPerson(601L, 7L))
                    .isInstanceOf(RouteNotPrecreatedException.class)
                    .hasMessageContaining("601");
        }

        @Test
        @DisplayName("TC13: row exists but already has deliveryPersonId → RouteAlreadyAssignedException")
        void alreadyAssigned_throwsRouteAlreadyAssigned() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 602L, 99L,
                    "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Pendiente", Instant.now()
            );
            // Constructor (id, orderId, deliveryPersonId, ...) — see entity overload set
            existing = new DeliveryRouteJpaEntity(1L, 602L, 99L,
                    "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "ASSIGNED", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(602L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> adapter.assignDeliveryPerson(602L, 7L))
                    .isInstanceOf(RouteAlreadyAssignedException.class)
                    .hasMessageContaining("602");
        }

        @Test
        @DisplayName("TC14: save throws DataIntegrityViolationException (UNIQUE) → translated to RouteAlreadyAssignedException")
        void uniqueViolation_translatedToRouteAlreadyAssigned() {
            // The row was pre-created with NULL deliveryPersonId; both this
            // claim and a concurrent one passed the FOR UPDATE lock window.
            // The DB-level UNIQUE(order_id) constraint (V5) catches it.
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 603L, null,
                    "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Pendiente", Instant.now()
            );
            when(jpaRepository.findByOrderIdForUpdate(603L)).thenReturn(Optional.of(existing));
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class)))
                    .thenThrow(new DataIntegrityViolationException(
                            "ERROR: duplicate key value violates unique constraint \"uq_delivery_routes_order_id\""));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> adapter.assignDeliveryPerson(603L, 7L))
                    .isInstanceOf(RouteAlreadyAssignedException.class)
                    .hasMessageContaining("603");
        }

        @Test
        @DisplayName("TC15: happy path — assigns courier, flips status to ASSIGNED, returns updated route")
        void happyPath_returnsAssignedRoute() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 604L, null,
                    "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Pendiente", Instant.now()
            );
            when(jpaRepository.findByOrderIdForUpdate(604L)).thenReturn(Optional.of(existing));
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class))).thenAnswer(inv -> inv.getArgument(0));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.assignDeliveryPerson(604L, 7L);

            assertThat(result.getOrderId()).isEqualTo(604L);
            assertThat(result.getDeliveryPersonId()).isEqualTo(7L);
            assertThat(result.getStatus()).isEqualTo(RouteStatus.ASSIGNED);
        }
    }

    @Nested
    @DisplayName("releaseDeliveryPerson")
    class ReleaseDeliveryPerson {

        @Test
        @DisplayName("libera la ruta del repartidor esperado y vuelve a PENDIENTE")
        void expectedCourier_releasesRoute() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 701L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Asignado", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(701L)).thenReturn(Optional.of(existing));
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.releaseDeliveryPerson(701L, 42L);

            assertThat(result.getDeliveryPersonId()).isNull();
            assertThat(result.getStatus()).isEqualTo(RouteStatus.PENDIENTE);
        }

        @Test
        @DisplayName("no libera una ruta asignada a otro repartidor")
        void differentCourier_throwsConflict() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 702L, 99L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Asignado", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(702L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThatThrownBy(() -> adapter.releaseDeliveryPerson(702L, 42L))
                    .isInstanceOf(RouteReleaseConflictException.class)
                    .hasMessageContaining("702");
            verify(jpaRepository, never()).save(any());
        }

        @Test
        @DisplayName("repetir una liberación ya aplicada es idempotente")
        void alreadyReleased_isIdempotent() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 703L, null, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Pendiente", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(703L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.releaseDeliveryPerson(703L, 42L);

            assertThat(result.getStatus()).isEqualTo(RouteStatus.PENDIENTE);
            verify(jpaRepository, never()).save(any());
        }

        @Test
        @DisplayName("no libera una ruta que ya estaba en camino")
        void routeInTransit_throwsConflict() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 704L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "En camino", Instant.now());
            when(jpaRepository.findByOrderIdForUpdate(704L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThatThrownBy(() -> adapter.releaseDeliveryPerson(704L, 42L))
                    .isInstanceOf(RouteReleaseConflictException.class);
        }

        @Test
        @DisplayName("una ruta inexistente no puede liberarse")
        void missingRoute_throwsRouteNotPrecreated() {
            when(jpaRepository.findByOrderIdForUpdate(705L)).thenReturn(Optional.empty());

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThatThrownBy(() -> adapter.releaseDeliveryPerson(705L, 42L))
                    .isInstanceOf(RouteNotPrecreatedException.class);
        }
    }

    @Nested
    @DisplayName("closeRoute")
    class CloseRoute {

        @Test
        @DisplayName("cierra una ruta activa con el estado solicitado")
        void activeRoute_closesWithTargetStatus() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 801L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "En camino", Instant.now());
            when(jpaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(existing));
            when(jpaRepository.save(any(DeliveryRouteJpaEntity.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.closeRoute(1L, RouteStatus.CANCELADO);

            assertThat(result.getStatus()).isEqualTo(RouteStatus.CANCELADO);
            assertThat(result.getDeliveryPersonId()).isEqualTo(42L);
        }

        @Test
        @DisplayName("repetir el mismo cierre es idempotente")
        void sameTerminalStatus_isIdempotent() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 802L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Cancelado", Instant.now());
            when(jpaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            DeliveryRoute result = adapter.closeRoute(1L, RouteStatus.CANCELADO);

            assertThat(result.getStatus()).isEqualTo(RouteStatus.CANCELADO);
            verify(jpaRepository, never()).save(any());
        }

        @Test
        @DisplayName("no se puede reemplazar un estado terminal diferente")
        void differentTerminalStatus_throwsConflict() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 803L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Cancelado", Instant.now());
            when(jpaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThatThrownBy(() -> adapter.closeRoute(1L, RouteStatus.RECHAZADO))
                    .isInstanceOf(RouteReleaseConflictException.class);
        }

        @Test
        @DisplayName("no se puede anular una ruta ya entregada")
        void deliveredRoute_throwsConflict() {
            DeliveryRouteJpaEntity existing = new DeliveryRouteJpaEntity(
                    1L, 804L, 42L, "Pickup", "Delivery",
                    new java.math.BigDecimal("3.0"), 20,
                    "Entregado", Instant.now());
            when(jpaRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(existing));

            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThatThrownBy(() -> adapter.closeRoute(1L, RouteStatus.CANCELADO))
                    .isInstanceOf(RouteReleaseConflictException.class);
        }
    }

    @Nested
    @DisplayName("Support aggregation queries")
    class SupportAggregationQueries {

        @Test
        @DisplayName("countRoutesByDeliveryPersonIdsAndStatusSince aggregates counts and skips empty input")
        void countRoutes_aggregatesAndSkipsEmpty() {
            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);
            Instant since = Instant.parse("2026-03-16T00:00:00Z");

            assertThat(adapter.countRoutesByDeliveryPersonIdsAndStatusSince(List.of(), RouteStatus.ENTREGADO, since))
                    .isEmpty();
            verifyNoInteractions(jpaRepository);

            when(jpaRepository.countByDeliveryPersonIdsAndStatusSince(
                    List.of(1L, 2L), "Entregado", since))
                    .thenReturn(List.<Object[]>of(new Object[]{1L, 7L}));

            Map<Long, Long> result = adapter.countRoutesByDeliveryPersonIdsAndStatusSince(
                    List.of(1L, 2L), RouteStatus.ENTREGADO, since);
            assertThat(result).containsExactlyEntriesOf(Map.of(1L, 7L));
        }

        @Test
        @DisplayName("findActiveOrderIdsByDeliveryPersonIds keeps first active order per courier")
        void findActiveOrderIds_keepsFirstPerCourier() {
            JpaRouteRepositoryAdapter adapter = new JpaRouteRepositoryAdapter(jpaRepository);

            assertThat(adapter.findActiveOrderIdsByDeliveryPersonIds(List.of())).isEmpty();
            verifyNoInteractions(jpaRepository);

            when(jpaRepository.findOrderIdsByDeliveryPersonIdsAndStatuses(
                    List.of(1L, 2L), List.of("Asignado", "Listo para retiro", "En camino")))
                    .thenReturn(List.<Object[]>of(
                            new Object[]{1L, 901L},
                            new Object[]{1L, 900L}));

            Map<Long, Long> result = adapter.findActiveOrderIdsByDeliveryPersonIds(List.of(1L, 2L));
            assertThat(result).containsExactlyEntriesOf(Map.of(1L, 901L));
        }
    }
}
