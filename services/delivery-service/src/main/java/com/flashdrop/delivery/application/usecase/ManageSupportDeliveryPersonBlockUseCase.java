package com.flashdrop.delivery.application.usecase;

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
import com.flashdrop.delivery.domain.model.DeliveryRoute;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class ManageSupportDeliveryPersonBlockUseCase {

    private static final int MAX_ACTOR_LENGTH = 254;
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;
    private static final Pattern FORBIDDEN_IN_REASON = Pattern.compile("[<>\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern ACTOR_EMAIL = Pattern.compile("^[^\\s\\p{Cntrl}@<>]+@[^\\s\\p{Cntrl}@<>]+\\.[^\\s\\p{Cntrl}@<>]+$");

    private final DeliveryPersonRepository deliveryPersonRepository;
    private final DeliveryPersonBlockEventRepository blockEventRepository;
    private final RouteRepository routeRepository;
    private final UserDirectoryPort userDirectoryPort;
    private final InternalOrdersClientPort internalOrdersClient;
    private final GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;
    private final TransactionOperations transactionOperations;
    private final Clock clock;

    private record BlockOutcome(boolean alreadyBlockedConflict, Long orderIdToRelease) {
    }

    @Autowired
    public ManageSupportDeliveryPersonBlockUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            RouteRepository routeRepository,
            UserDirectoryPort userDirectoryPort,
            InternalOrdersClientPort internalOrdersClient,
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase,
            PlatformTransactionManager transactionManager) {
        this(
                deliveryPersonRepository,
                blockEventRepository,
                routeRepository,
                userDirectoryPort,
                internalOrdersClient,
                getSupportDeliveryPersonsUseCase,
                new TransactionTemplate(transactionManager),
                Clock.systemUTC());
    }

    ManageSupportDeliveryPersonBlockUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            RouteRepository routeRepository,
            UserDirectoryPort userDirectoryPort,
            InternalOrdersClientPort internalOrdersClient,
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase,
            Clock clock) {
        this(
                deliveryPersonRepository,
                blockEventRepository,
                routeRepository,
                userDirectoryPort,
                internalOrdersClient,
                getSupportDeliveryPersonsUseCase,
                TransactionOperations.withoutTransaction(),
                clock);
    }

    private ManageSupportDeliveryPersonBlockUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            RouteRepository routeRepository,
            UserDirectoryPort userDirectoryPort,
            InternalOrdersClientPort internalOrdersClient,
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase,
            TransactionOperations transactionOperations,
            Clock clock) {
        this.deliveryPersonRepository = deliveryPersonRepository;
        this.blockEventRepository = blockEventRepository;
        this.routeRepository = routeRepository;
        this.userDirectoryPort = userDirectoryPort;
        this.internalOrdersClient = internalOrdersClient;
        this.getSupportDeliveryPersonsUseCase = getSupportDeliveryPersonsUseCase;
        this.transactionOperations = transactionOperations;
        this.clock = clock;
    }

    public SupportDeliveryPersonDetailResponse block(
            Long id,
            String actor,
            String idempotencyKey,
            String reason,
            boolean force) {
        String normalizedActor = requireActorEmail(actor);
        String normalizedKey = requireNonBlank(idempotencyKey, "Idempotency-Key header is required", MAX_IDEMPOTENCY_KEY_LENGTH);
        String normalizedReason = requireReason(reason);

        BlockOutcome outcome = transactionOperations.execute(status -> {
            SupportDeliveryPersonView person = deliveryPersonRepository.findSupportByIdForUpdate(id)
                    .orElseThrow(() -> new DeliveryPersonNotFoundException(id));

            boolean sameKey = blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(
                    id, BlockAction.BLOCK, normalizedKey).isPresent();

            if (!person.active()) {
                if (force) {
                    Long activeOrderId = routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(id)).get(id);
                    Long releasableOrderId = findReleasableOrderId(activeOrderId);
                    if (releasableOrderId != null) {
                        return new BlockOutcome(false, releasableOrderId);
                    }
                }
                return new BlockOutcome(!sameKey, null);
            }

            if (sameKey) {
                return new BlockOutcome(false, null);
            }

            Long activeOrderId = routeRepository.findActiveOrderIdsByDeliveryPersonIds(List.of(id)).get(id);
            if (activeOrderId != null && !force) {
                throw new DeliveryPersonActiveRouteConflictException(id, activeOrderId);
            }
            Long releasableOrderId = force ? findReleasableOrderId(activeOrderId) : null;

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
            return new BlockOutcome(false, force ? releasableOrderId : null);
        });

        if (outcome != null && outcome.orderIdToRelease() != null) {
            internalOrdersClient.releaseSupportOrder(
                    outcome.orderIdToRelease(),
                    id,
                    normalizedReason,
                    normalizedActor,
                    normalizedKey);
        }

        SupportDeliveryPersonDetailResponse current = getSupportDeliveryPersonsUseCase.getById(id);
        if (outcome != null && outcome.alreadyBlockedConflict()) {
            throw new DeliveryPersonStateConflictException(
                    "Delivery person " + id + " is already blocked",
                    current);
        }
        return current;
    }

    private Long findReleasableOrderId(Long activeOrderId) {
        if (activeOrderId == null) {
            return null;
        }
        return routeRepository.findByOrderId(activeOrderId)
                .map(DeliveryRoute::getStatus)
                .filter(status -> status == RouteStatus.ASSIGNED || status == RouteStatus.RETIRAR_PEDIDO)
                .map(ignored -> activeOrderId)
                .orElse(null);
    }

    public SupportDeliveryPersonDetailResponse unblock(
            Long id,
            String actor,
            String idempotencyKey,
            String reason) {
        String normalizedActor = requireActorEmail(actor);
        String normalizedKey = requireNonBlank(idempotencyKey, "Idempotency-Key header is required", MAX_IDEMPOTENCY_KEY_LENGTH);
        String normalizedReason = requireReason(reason);

        Boolean alreadyActiveConflict = transactionOperations.execute(status -> {
            SupportDeliveryPersonView person = deliveryPersonRepository.findSupportByIdForUpdate(id)
                    .orElseThrow(() -> new DeliveryPersonNotFoundException(id));

            if (blockEventRepository.findByDeliveryPersonIdAndActionAndIdempotencyKey(
                    id, BlockAction.UNBLOCK, normalizedKey).isPresent()) {
                return false;
            }

            if (person.active()) {
                return true;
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
            return false;
        });

        SupportDeliveryPersonDetailResponse current = getSupportDeliveryPersonsUseCase.getById(id);
        if (Boolean.TRUE.equals(alreadyActiveConflict)) {
            throw new DeliveryPersonStateConflictException(
                    "Delivery person " + id + " is already active",
                    current);
        }
        return current;
    }

    private static String requireActorEmail(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("X-Support-Actor header is required");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_ACTOR_LENGTH || !ACTOR_EMAIL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("X-Support-Actor must be a valid email address");
        }
        return normalized;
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
        if (FORBIDDEN_IN_REASON.matcher(trimmed).find()) {
            throw new IllegalArgumentException("reason must not contain <, > or control characters");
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
