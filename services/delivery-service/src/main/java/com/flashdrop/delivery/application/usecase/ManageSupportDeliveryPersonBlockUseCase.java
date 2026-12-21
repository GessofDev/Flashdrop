package com.flashdrop.delivery.application.usecase;

import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRecord;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRepository;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.application.port.outbound.SupportDeliveryPersonView;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.domain.exception.DeliveryPersonActiveRouteConflictException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonStateConflictException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class ManageSupportDeliveryPersonBlockUseCase {

    private final DeliveryPersonRepository deliveryPersonRepository;
    private final DeliveryPersonBlockEventRepository blockEventRepository;
    private final RouteRepository routeRepository;
    private final UserDirectoryPort userDirectoryPort;
    private final GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;
    private final Clock clock;

    @Autowired
    public ManageSupportDeliveryPersonBlockUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            RouteRepository routeRepository,
            UserDirectoryPort userDirectoryPort,
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase) {
        this(
                deliveryPersonRepository,
                blockEventRepository,
                routeRepository,
                userDirectoryPort,
                getSupportDeliveryPersonsUseCase,
                Clock.systemUTC());
    }

    ManageSupportDeliveryPersonBlockUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            RouteRepository routeRepository,
            UserDirectoryPort userDirectoryPort,
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase,
            Clock clock) {
        this.deliveryPersonRepository = deliveryPersonRepository;
        this.blockEventRepository = blockEventRepository;
        this.routeRepository = routeRepository;
        this.userDirectoryPort = userDirectoryPort;
        this.getSupportDeliveryPersonsUseCase = getSupportDeliveryPersonsUseCase;
        this.clock = clock;
    }

    @Transactional
    public SupportDeliveryPersonDetailResponse block(
            Long id,
            String actor,
            String idempotencyKey,
            String reason,
            boolean force) {
        String normalizedActor = requireNonBlank(actor, "X-Support-Actor header is required", 255);
        String normalizedKey = requireNonBlank(idempotencyKey, "Idempotency-Key header is required", 128);
        String normalizedReason = requireReason(reason);

        SupportDeliveryPersonView person = deliveryPersonRepository.findSupportByIdForUpdate(id)
                .orElseThrow(() -> new DeliveryPersonNotFoundException(id));

        if (blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(
                id, BlockAction.BLOCK, normalizedKey).isPresent()) {
            return getSupportDeliveryPersonsUseCase.getById(id);
        }

        if (!person.active()) {
            SupportDeliveryPersonDetailResponse current = getSupportDeliveryPersonsUseCase.getById(id);
            throw new DeliveryPersonStateConflictException(
                    "Delivery person " + id + " is already blocked",
                    current);
        }

        Map<Long, Long> activeOrders = routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(id));
        Long activeOrderId = activeOrders.get(id);
        if (activeOrderId != null) {
            if (!force) {
                throw new DeliveryPersonActiveRouteConflictException(id, activeOrderId);
            }
            routeRepository.releaseDeliveryPerson(activeOrderId, id);
        }

        deliveryPersonRepository.updateActive(id, false);
        Instant now = clock.instant();
        blockEventRepository.save(new DeliveryPersonBlockEventRecord(
                null,
                id,
                BlockAction.BLOCK,
                normalizedReason,
                normalizedActor,
                normalizedKey,
                now));

        Long authUserId = parseAuthUserId(person.userId());
        userDirectoryPort.suspendUser(authUserId, normalizedReason, normalizedActor);

        return getSupportDeliveryPersonsUseCase.getById(id);
    }

    @Transactional
    public SupportDeliveryPersonDetailResponse unblock(
            Long id,
            String actor,
            String idempotencyKey,
            String reason) {
        String normalizedActor = requireNonBlank(actor, "X-Support-Actor header is required", 255);
        String normalizedKey = requireNonBlank(idempotencyKey, "Idempotency-Key header is required", 128);
        String normalizedReason = requireReason(reason);

        SupportDeliveryPersonView person = deliveryPersonRepository.findSupportByIdForUpdate(id)
                .orElseThrow(() -> new DeliveryPersonNotFoundException(id));

        if (blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(
                id, BlockAction.UNBLOCK, normalizedKey).isPresent()) {
            return getSupportDeliveryPersonsUseCase.getById(id);
        }

        if (person.active()) {
            SupportDeliveryPersonDetailResponse current = getSupportDeliveryPersonsUseCase.getById(id);
            throw new DeliveryPersonStateConflictException(
                    "Delivery person " + id + " is already active",
                    current);
        }

        deliveryPersonRepository.updateActive(id, true);
        Instant now = clock.instant();
        blockEventRepository.save(new DeliveryPersonBlockEventRecord(
                null,
                id,
                BlockAction.UNBLOCK,
                normalizedReason,
                normalizedActor,
                normalizedKey,
                now));

        Long authUserId = parseAuthUserId(person.userId());
        userDirectoryPort.reactivateUser(authUserId, normalizedReason, normalizedActor);

        return getSupportDeliveryPersonsUseCase.getById(id);
    }

    private static String requireNonBlank(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException("Header value exceeds maximum length of " + maxLength);
        }
        return trimmed;
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason is required");
        }
        String trimmed = reason.trim();
        if (trimmed.length() < 10 || trimmed.length() > 500) {
            throw new IllegalArgumentException("reason must be between 10 and 500 characters");
        }
        return trimmed;
    }

    private static Long parseAuthUserId(String userId) {
        try {
            return Long.parseLong(userId.trim());
        } catch (NumberFormatException | NullPointerException ex) {
            throw new IllegalStateException("Invalid auth userId for delivery person: " + userId, ex);
        }
    }
}
