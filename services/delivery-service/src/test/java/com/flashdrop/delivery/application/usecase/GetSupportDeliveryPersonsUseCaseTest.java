package com.flashdrop.delivery.application.usecase;

import com.flashdrop.delivery.application.dto.ActiveBlockInfo;
import com.flashdrop.delivery.application.dto.FailedDeliveryInfo;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRecord;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRepository;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.FailedDeliveryView;
import com.flashdrop.delivery.application.port.outbound.InternalUserSummary;
import com.flashdrop.delivery.application.port.outbound.PagedResult;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.application.port.outbound.SupportDeliveryPersonView;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.application.port.outbound.UserNameSummary;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSupportDeliveryPersonsUseCaseTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-04-15T12:00:00Z");

    @Mock
    private DeliveryPersonRepository deliveryPersonRepository;

    @Mock
    private RouteRepository routeRepository;

    @Mock
    private DeliveryPersonBlockEventRepository blockEventRepository;

    @Mock
    private UserDirectoryPort userDirectoryPort;

    private GetSupportDeliveryPersonsUseCase useCase;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        useCase = new GetSupportDeliveryPersonsUseCase(
                deliveryPersonRepository,
                routeRepository,
                blockEventRepository,
                userDirectoryPort,
                fixedClock);
    }

    @Test
    void list_whenQueryBlank_batchesUserLookupAndAggregatesStatsWithoutPii() {
        List<SupportDeliveryPersonView> views = List.of(
                new SupportDeliveryPersonView(1L, "101", true),
                new SupportDeliveryPersonView(2L, "102", false),
                new SupportDeliveryPersonView(3L, "103", true));
        when(deliveryPersonRepository.findSupportPage(0, 20))
                .thenReturn(new PagedResult<>(views, 0, 20, 3L, 1));
        when(userDirectoryPort.findUsersByIds(List.of(101L, 102L, 103L)))
                .thenReturn(Map.of(
                        101L, new UserNameSummary(101L, "Ana", "perez"),
                        102L, new UserNameSummary(102L, "Carlos", null),
                        103L, new UserNameSummary(103L, "Maria", "  ")));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                List.of(1L, 2L, 3L), RouteStatus.ENTREGADO, FIXED_NOW.minus(30, ChronoUnit.DAYS)))
                .thenReturn(Map.of(1L, 12L, 3L, 4L));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                List.of(1L, 2L, 3L), RouteStatus.CANCELADO, FIXED_NOW.minus(7, ChronoUnit.DAYS)))
                .thenReturn(Map.of(2L, 2L));
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L, 2L, 3L)))
                .thenReturn(Map.of(1L, 9001L));

        SupportDeliveryPersonPageResponse response = useCase.list("   ", 0, 20);

        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(20);
        assertThat(response.totalElements()).isEqualTo(3L);
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.items()).hasSize(3);

        assertThat(response.items().get(0)).satisfies(item -> {
            assertThat(item.id()).isEqualTo(1L);
            assertThat(item.userId()).isEqualTo("101");
            assertThat(item.nombre()).isEqualTo("Ana P.");
            assertThat(item.estado()).isEqualTo("ACTIVO");
            assertThat(item.entregas30d()).isEqualTo(12L);
            assertThat(item.cancelaciones7d()).isZero();
            assertThat(item.orderId()).isEqualTo(9001L);
        });
        assertThat(response.items().get(1)).satisfies(item -> {
            assertThat(item.nombre()).isEqualTo("Carlos");
            assertThat(item.estado()).isEqualTo("BLOQUEADO");
            assertThat(item.entregas30d()).isZero();
            assertThat(item.cancelaciones7d()).isEqualTo(2L);
            assertThat(item.orderId()).isNull();
        });
        assertThat(response.items().get(2).nombre()).isEqualTo("Maria");

        verify(userDirectoryPort, times(1)).findUsersByIds(List.of(101L, 102L, 103L));
    }

    @Test
    void list_whenQueryIsNumeric_filtersByExactDeliveryPersonId() {
        SupportDeliveryPersonView view = new SupportDeliveryPersonView(42L, "500", true);
        when(deliveryPersonRepository.findSupportById(42L)).thenReturn(Optional.of(view));
        when(userDirectoryPort.findUsersByIds(List.of(500L)))
                .thenReturn(Map.of(500L, new UserNameSummary(500L, "Sofia", "Lopez")));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                eq(List.of(42L)), any(), any()))
                .thenReturn(Map.of());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(42L)))
                .thenReturn(Map.of());

        SupportDeliveryPersonPageResponse response = useCase.list("42", 0, 20);

        assertThat(response.totalElements()).isEqualTo(1L);
        assertThat(response.totalPages()).isEqualTo(1);
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().getFirst().id()).isEqualTo(42L);
        assertThat(response.items().getFirst().nombre()).isEqualTo("Sofia L.");
    }

    @Test
    void list_whenQueryIsNonNumericTextAndAuthReturnsEmpty_returnsEmptyPage() {
        when(userDirectoryPort.searchCouriersByName("ana", 50)).thenReturn(List.of());

        SupportDeliveryPersonPageResponse response = useCase.list("ana", 0, 20);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(20);
        verifyNoInteractions(deliveryPersonRepository, routeRepository);
    }

    @Test
    void list_whenQueryIsNonNumericTextAndAuthMatches_returnsMatchingDeliveryPersons() {
        when(userDirectoryPort.searchCouriersByName("ana", 50))
                .thenReturn(List.of(new InternalUserSummary(101L, "Ana", "Perez")));
        when(deliveryPersonRepository.findSupportPageByUserIds(List.of("101"), 0, 20))
                .thenReturn(new PagedResult<>(
                        List.of(new SupportDeliveryPersonView(1L, "101", true)),
                        0, 20, 1L, 1));
        when(userDirectoryPort.findUsersByIds(List.of(101L)))
                .thenReturn(Map.of(101L, new UserNameSummary(101L, "Ana", "Perez")));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(eq(List.of(1L)), any(), any()))
                .thenReturn(Map.of());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of());

        SupportDeliveryPersonPageResponse response = useCase.list("ana", 0, 20);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().getFirst().id()).isEqualTo(1L);
        assertThat(response.items().getFirst().nombre()).isEqualTo("Ana P.");
    }

    @Test
    void list_whenPaginationInvalid_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> useCase.list(null, -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.list(null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.list(null, 0, 51))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(deliveryPersonRepository, routeRepository, userDirectoryPort);
    }

    @Test
    void list_whenTextQueryOutOfRange_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> useCase.list("a", 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.list("a".repeat(61), 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(userDirectoryPort, deliveryPersonRepository);
    }

    @Test
    void getById_whenFound_returnsDetailWithNullActiveBlock() {
        Instant failedAt = Instant.parse("2026-04-13T18:15:00Z");
        when(deliveryPersonRepository.findSupportById(7L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(7L, "707", true)));
        when(userDirectoryPort.findUsersByIds(List.of(707L)))
                .thenReturn(Map.of(707L, new UserNameSummary(707L, "Diego", "Torres")));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                List.of(7L), RouteStatus.ENTREGADO, FIXED_NOW.minus(30, ChronoUnit.DAYS)))
                .thenReturn(Map.of(7L, 5L));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                List.of(7L), RouteStatus.CANCELADO, FIXED_NOW.minus(7, ChronoUnit.DAYS)))
                .thenReturn(Map.of(7L, 1L));
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(7L)))
                .thenReturn(Map.of(7L, 888L));
        when(routeRepository.findRecentFailedDeliveries(7L, 10))
                .thenReturn(List.of(new FailedDeliveryView(401L, failedAt, "Cancelado")));

        SupportDeliveryPersonDetailResponse detail = useCase.getById(7L);

        assertThat(detail.id()).isEqualTo(7L);
        assertThat(detail.userId()).isEqualTo("707");
        assertThat(detail.nombre()).isEqualTo("Diego T.");
        assertThat(detail.estado()).isEqualTo("ACTIVO");
        assertThat(detail.entregas30d()).isEqualTo(5L);
        assertThat(detail.cancelaciones7d()).isEqualTo(1L);
        assertThat(detail.orderId()).isEqualTo(888L);
        assertThat(detail.activeBlock()).isNull();
        assertThat(detail.recentFailedDeliveries())
                .containsExactly(new FailedDeliveryInfo(401L, failedAt, "Cancelado"));
    }

    @Test
    void getById_whenBlocked_populatesActiveBlockFromLatestBlockEvent() {
        Instant blockedAt = Instant.parse("2026-04-14T09:30:00Z");
        when(deliveryPersonRepository.findSupportById(8L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(8L, "808", false)));
        when(userDirectoryPort.findUsersByIds(List.of(808L)))
                .thenReturn(Map.of(808L, new UserNameSummary(808L, "Lucia", "Gomez")));
        when(routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                eq(List.of(8L)), any(), any()))
                .thenReturn(Map.of());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(8L)))
                .thenReturn(Map.of());
        when(blockEventRepository.findLatestByDeliveryPersonIdAndAction(8L, BlockAction.BLOCK))
                .thenReturn(Optional.of(new DeliveryPersonBlockEventRecord(
                        10L,
                        8L,
                        BlockAction.BLOCK,
                        "Conducta inapropiada reportada",
                        "soporte@flashdrop.cl",
                        "idem-1",
                        blockedAt)));

        SupportDeliveryPersonDetailResponse detail = useCase.getById(8L);

        assertThat(detail.estado()).isEqualTo("BLOQUEADO");
        assertThat(detail.activeBlock()).isEqualTo(new ActiveBlockInfo(
                "Conducta inapropiada reportada",
                blockedAt,
                "soporte@flashdrop.cl"));
    }

    @Test
    void getById_whenNotFound_throwsDeliveryPersonNotFoundException() {
        when(deliveryPersonRepository.findSupportById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.getById(999L))
                .isInstanceOf(DeliveryPersonNotFoundException.class);
        verifyNoInteractions(routeRepository, userDirectoryPort);
    }
}
