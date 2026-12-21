package com.flashdrop.delivery.application.usecase;

import com.flashdrop.delivery.application.dto.ActiveBlockInfo;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRecord;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRepository;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.InternalOrdersClientPort;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.application.port.outbound.SupportDeliveryPersonView;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.domain.exception.DeliveryPersonActiveRouteConflictException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonStateConflictException;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;
import com.flashdrop.delivery.domain.model.DeliveryRoute;
import com.flashdrop.delivery.domain.valueobjects.Distance;
import com.flashdrop.delivery.domain.valueobjects.EstimatedTime;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageSupportDeliveryPersonBlockUseCaseTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-04-15T12:00:00Z");

    @Mock
    private DeliveryPersonRepository deliveryPersonRepository;

    @Mock
    private DeliveryPersonBlockEventRepository blockEventRepository;

    @Mock
    private RouteRepository routeRepository;

    @Mock
    private UserDirectoryPort userDirectoryPort;

    @Mock
    private InternalOrdersClientPort internalOrdersClient;

    @Mock
    private GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;

    private ManageSupportDeliveryPersonBlockUseCase useCase;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        useCase = new ManageSupportDeliveryPersonBlockUseCase(
                deliveryPersonRepository,
                blockEventRepository,
                routeRepository,
                userDirectoryPort,
                internalOrdersClient,
                getSupportDeliveryPersonsUseCase,
                fixedClock);
    }

    private static DeliveryRoute routeWithStatus(long orderId, RouteStatus status) {
        return new DeliveryRoute(
                50L, orderId, 1L, "Pickup", "Delivery",
                Distance.zero(), EstimatedTime.zero(), status, FIXED_NOW);
    }

    @Test
    void block_whenActiveAndNoRoute_blocksSavesEventAndSuspendsAuth() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of());
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, null,
                new ActiveBlockInfo("Incumplimiento grave", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", false);

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository).updateActive(1L, false);
        verify(blockEventRepository).save(new DeliveryPersonBlockEventRecord(
                null, 1L, BlockAction.BLOCK, "Incumplimiento grave", "soporte@flashdrop.cl", "idem-1", FIXED_NOW));
        verify(userDirectoryPort).suspendUser(101L, "Incumplimiento grave", "soporte@flashdrop.cl");
    }

    @Test
    void block_whenSameIdempotencyKey_returnsCurrentDetailWithoutReexecuting() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", false)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.of(new DeliveryPersonBlockEventRecord(
                        10L, 1L, BlockAction.BLOCK, "Incumplimiento grave", "soporte@flashdrop.cl", "idem-1", FIXED_NOW)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, null,
                new ActiveBlockInfo("Incumplimiento grave", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", false);

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verify(blockEventRepository, never()).save(any());
        verifyNoInteractions(routeRepository, userDirectoryPort);
    }

    @Test
    void block_whenAlreadyBlockedWithDifferentKey_throwsStateConflictWithCurrentState() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", false)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-2"))
                .thenReturn(Optional.empty());
        SupportDeliveryPersonDetailResponse current = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, null,
                new ActiveBlockInfo("Previo", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(current);

        assertThatThrownBy(() -> useCase.block(1L, "soporte@flashdrop.cl", "idem-2", "Otro motivo valido", false))
                .isInstanceOf(DeliveryPersonStateConflictException.class)
                .satisfies(ex -> assertThat(((DeliveryPersonStateConflictException) ex).getCurrentState())
                        .isEqualTo(current));
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verifyNoInteractions(userDirectoryPort);
    }

    @Test
    void block_whenActiveRouteAndForceFalse_throwsActiveRouteConflictWithOrderId() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of(1L, 9001L));

        assertThatThrownBy(() -> useCase.block(1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", false))
                .isInstanceOf(DeliveryPersonActiveRouteConflictException.class)
                .satisfies(ex -> assertThat(((DeliveryPersonActiveRouteConflictException) ex).getOrderId())
                        .isEqualTo(9001L));
        verify(routeRepository, never()).releaseDeliveryPerson(any(), any());
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verifyNoInteractions(userDirectoryPort);
    }

    @Test
    void block_whenActiveRouteAndForceTrue_blocksFirstThenCallsOrdersRelease() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of(1L, 9001L));
        when(routeRepository.findByOrderId(9001L))
                .thenReturn(Optional.of(routeWithStatus(9001L, RouteStatus.ASSIGNED)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, null,
                new ActiveBlockInfo("Incumplimiento grave", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", true);

        assertThat(result).isEqualTo(expected);
        verify(routeRepository, never()).releaseDeliveryPerson(any(), any());
        verify(deliveryPersonRepository).updateActive(1L, false);
        verify(userDirectoryPort).suspendUser(101L, "Incumplimiento grave", "soporte@flashdrop.cl");
        verify(internalOrdersClient).releaseSupportOrder(
                9001L, 1L, "Incumplimiento grave", "soporte@flashdrop.cl", "idem-1");
    }

    @Test
    void block_whenRouteEnCaminoAndForceTrue_blocksWithoutReleasingOrder() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of(1L, 9001L));
        when(routeRepository.findByOrderId(9001L))
                .thenReturn(Optional.of(routeWithStatus(9001L, RouteStatus.EN_CAMINO)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, 9001L,
                new ActiveBlockInfo("Incumplimiento grave", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", true);

        assertThat(result.orderId()).isEqualTo(9001L);
        verify(deliveryPersonRepository).updateActive(1L, false);
        verify(userDirectoryPort).suspendUser(101L, "Incumplimiento grave", "soporte@flashdrop.cl");
        verifyNoInteractions(internalOrdersClient);
    }

    @Test
    void block_whenAlreadyBlockedWithReleasableRouteAndForceTrue_retriesOnlyOrdersRelease() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", false)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-retry"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of(1L, 9001L));
        when(routeRepository.findByOrderId(9001L))
                .thenReturn(Optional.of(routeWithStatus(9001L, RouteStatus.RETIRAR_PEDIDO)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 5L, 0L, null,
                new ActiveBlockInfo("Previo", FIXED_NOW, "soporte@flashdrop.cl"),
                List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-retry", "Reintento de liberacion", true);

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verify(blockEventRepository, never()).save(any());
        verifyNoInteractions(userDirectoryPort);
        verify(internalOrdersClient).releaseSupportOrder(
                9001L, 1L, "Reintento de liberacion", "soporte@flashdrop.cl", "idem-retry");
    }

    @Test
    void block_whenSameIdempotencyKeyAfterUnblock_returnsCurrentWithoutReblocking() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.of(new DeliveryPersonBlockEventRecord(
                        10L, 1L, BlockAction.BLOCK, "Incumplimiento grave", "soporte@flashdrop.cl", "idem-1", FIXED_NOW)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 5L, 0L, null, null, List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", true);

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verify(blockEventRepository, never()).save(any());
        verifyNoInteractions(userDirectoryPort, internalOrdersClient, routeRepository);
    }

    @Test
    void block_whenAuthUnavailable_propagatesExceptionForTransactionRollback() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.BLOCK, "idem-1"))
                .thenReturn(Optional.empty());
        when(routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(1L)))
                .thenReturn(Map.of());
        doThrow(new UserDirectoryUnavailableException(new RuntimeException("down")))
                .when(userDirectoryPort).suspendUser(101L, "Incumplimiento grave", "soporte@flashdrop.cl");

        assertThatThrownBy(() -> useCase.block(1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", false))
                .isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void block_whenActorNotEmailOrReasonHasForbiddenChars_throwsIllegalArgument() {
        assertThatThrownBy(() -> useCase.block(1L, "admin-local", "idem-1", "Incumplimiento grave", false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> useCase.block(1L, "soporte@flashdrop.cl", "idem-1", "Motivo con <script>", false))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(deliveryPersonRepository, blockEventRepository, routeRepository, userDirectoryPort);
    }

    @Test
    void block_whenDeliveryPersonNotFound_throwsNotFound() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.block(999L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento grave", false))
                .isInstanceOf(DeliveryPersonNotFoundException.class);
    }

    @Test
    void unblock_whenBlocked_reactivatesSavesEventAndCallsAuth() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", false)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.UNBLOCK, "idem-u1"))
                .thenReturn(Optional.empty());
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 5L, 0L, null, null, List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.unblock(
                1L, "soporte@flashdrop.cl", "idem-u1", "Apelacion revisada y aprobada");

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository).updateActive(1L, true);
        verify(blockEventRepository).save(new DeliveryPersonBlockEventRecord(
                null, 1L, BlockAction.UNBLOCK, "Apelacion revisada y aprobada", "soporte@flashdrop.cl", "idem-u1", FIXED_NOW));
        verify(userDirectoryPort).reactivateUser(101L, "Apelacion revisada y aprobada", "soporte@flashdrop.cl");
    }

    @Test
    void unblock_whenSameIdempotencyKey_returnsCurrentDetailWithoutReexecuting() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.UNBLOCK, "idem-u1"))
                .thenReturn(Optional.of(new DeliveryPersonBlockEventRecord(
                        11L, 1L, BlockAction.UNBLOCK, "Apelacion revisada", "soporte@flashdrop.cl", "idem-u1", FIXED_NOW)));
        SupportDeliveryPersonDetailResponse expected = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 5L, 0L, null, null, List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(expected);

        SupportDeliveryPersonDetailResponse result = useCase.unblock(
                1L, "soporte@flashdrop.cl", "idem-u1", "Apelacion revisada y aprobada");

        assertThat(result).isEqualTo(expected);
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verify(blockEventRepository, never()).save(any());
        verifyNoInteractions(userDirectoryPort);
    }

    @Test
    void unblock_whenAlreadyActiveWithDifferentKey_throwsStateConflict() {
        when(deliveryPersonRepository.findSupportByIdForUpdate(1L))
                .thenReturn(Optional.of(new SupportDeliveryPersonView(1L, "101", true)));
        when(blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(1L, BlockAction.UNBLOCK, "idem-u2"))
                .thenReturn(Optional.empty());
        SupportDeliveryPersonDetailResponse current = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 5L, 0L, null, null, List.of());
        when(getSupportDeliveryPersonsUseCase.getById(1L)).thenReturn(current);

        assertThatThrownBy(() -> useCase.unblock(1L, "soporte@flashdrop.cl", "idem-u2", "Apelacion revisada y aprobada"))
                .isInstanceOf(DeliveryPersonStateConflictException.class);
        verify(deliveryPersonRepository, never()).updateActive(any(), any(Boolean.class));
        verifyNoInteractions(userDirectoryPort);
    }
}
