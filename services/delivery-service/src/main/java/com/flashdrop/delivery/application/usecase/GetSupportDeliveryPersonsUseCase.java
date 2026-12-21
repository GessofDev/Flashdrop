package com.flashdrop.delivery.application.usecase;

import com.flashdrop.delivery.application.dto.ActiveBlockInfo;
import com.flashdrop.delivery.application.dto.FailedDeliveryInfo;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonItemResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.port.outbound.BlockAction;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonBlockEventRepository;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.InternalUserSummary;
import com.flashdrop.delivery.application.port.outbound.PagedResult;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.application.port.outbound.SupportDeliveryPersonView;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.application.port.outbound.UserNameSummary;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class GetSupportDeliveryPersonsUseCase {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MIN_TEXT_QUERY_LENGTH = 2;
    private static final int MAX_TEXT_QUERY_LENGTH = 60;
    private static final int RECENT_FAILED_DELIVERIES_LIMIT = 10;
    private static final Pattern NUMERIC_QUERY = Pattern.compile("^\\d+$");
    private static final String STATUS_ACTIVE = "ACTIVO";
    private static final String STATUS_BLOCKED = "BLOQUEADO";

    private final DeliveryPersonRepository deliveryPersonRepository;
    private final RouteRepository routeRepository;
    private final DeliveryPersonBlockEventRepository blockEventRepository;
    private final UserDirectoryPort userDirectoryPort;
    private final Clock clock;

    @Autowired
    public GetSupportDeliveryPersonsUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            RouteRepository routeRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            UserDirectoryPort userDirectoryPort) {
        this(deliveryPersonRepository, routeRepository, blockEventRepository, userDirectoryPort, Clock.systemUTC());
    }

    GetSupportDeliveryPersonsUseCase(
            DeliveryPersonRepository deliveryPersonRepository,
            RouteRepository routeRepository,
            DeliveryPersonBlockEventRepository blockEventRepository,
            UserDirectoryPort userDirectoryPort,
            Clock clock) {
        this.deliveryPersonRepository = deliveryPersonRepository;
        this.routeRepository = routeRepository;
        this.blockEventRepository = blockEventRepository;
        this.userDirectoryPort = userDirectoryPort;
        this.clock = clock;
    }

    public SupportDeliveryPersonPageResponse list(String q, int page, int size) {
        validatePagination(page, size);

        PagedResult<SupportDeliveryPersonView> pageResult = resolvePage(q, page, size);
        if (pageResult.items().isEmpty()) {
            return new SupportDeliveryPersonPageResponse(
                    List.of(),
                    pageResult.page(),
                    pageResult.size(),
                    pageResult.totalElements(),
                    pageResult.totalPages());
        }

        List<SupportDeliveryPersonItemResponse> items = enrichItems(pageResult.items());
        return new SupportDeliveryPersonPageResponse(
                items,
                pageResult.page(),
                pageResult.size(),
                pageResult.totalElements(),
                pageResult.totalPages());
    }

    public SupportDeliveryPersonDetailResponse getById(Long id) {
        SupportDeliveryPersonView person = deliveryPersonRepository.findSupportById(id)
                .orElseThrow(() -> new DeliveryPersonNotFoundException(id));

        SupportDeliveryPersonItemResponse item = enrichItems(List.of(person)).getFirst();
        ActiveBlockInfo activeBlock = person.active()
                ? null
                : blockEventRepository.findLatestByDeliveryPersonIdAndAction(person.id(), BlockAction.BLOCK)
                        .map(event -> new ActiveBlockInfo(event.reason(), event.createdAt(), event.actor()))
                        .orElse(null);

        List<FailedDeliveryInfo> recentFailedDeliveries = routeRepository
                .findRecentFailedDeliveries(person.id(), RECENT_FAILED_DELIVERIES_LIMIT)
                .stream()
                .map(failed -> new FailedDeliveryInfo(failed.orderId(), failed.failedAt(), failed.reason()))
                .toList();

        return new SupportDeliveryPersonDetailResponse(
                item.id(),
                item.userId(),
                item.nombre(),
                item.estado(),
                item.entregas30d(),
                item.cancelaciones7d(),
                item.orderId(),
                activeBlock,
                recentFailedDeliveries);
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
    }

    private PagedResult<SupportDeliveryPersonView> resolvePage(String q, int page, int size) {
        if (q == null || q.isBlank()) {
            return deliveryPersonRepository.findSupportPage(page, size);
        }
        String trimmed = q.trim();
        if (!NUMERIC_QUERY.matcher(trimmed).matches()) {
            if (trimmed.length() < MIN_TEXT_QUERY_LENGTH || trimmed.length() > MAX_TEXT_QUERY_LENGTH) {
                throw new IllegalArgumentException(
                        "q must be between " + MIN_TEXT_QUERY_LENGTH + " and " + MAX_TEXT_QUERY_LENGTH + " characters");
            }
            List<InternalUserSummary> matchedUsers = userDirectoryPort.searchCouriersByName(trimmed, MAX_PAGE_SIZE);
            if (matchedUsers.isEmpty()) {
                return new PagedResult<>(List.of(), page, size, 0L, 0);
            }
            List<String> userIds = matchedUsers.stream()
                    .map(InternalUserSummary::id)
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .distinct()
                    .toList();
            return deliveryPersonRepository.findSupportPageByUserIds(userIds, page, size);
        }
        long id;
        try {
            id = Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            return new PagedResult<>(List.of(), page, size, 0L, 0);
        }
        return deliveryPersonRepository.findSupportById(id)
                .map(found -> new PagedResult<>(
                        page == 0 ? List.of(found) : List.of(),
                        page,
                        size,
                        1L,
                        1))
                .orElseGet(() -> new PagedResult<>(List.of(), page, size, 0L, 0));
    }

    private List<SupportDeliveryPersonItemResponse> enrichItems(List<SupportDeliveryPersonView> persons) {
        List<Long> deliveryPersonIds = persons.stream()
                .map(SupportDeliveryPersonView::id)
                .toList();

        List<Long> authUserIds = persons.stream()
                .map(SupportDeliveryPersonView::userId)
                .map(GetSupportDeliveryPersonsUseCase::parseUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<Long, UserNameSummary> usersById = authUserIds.isEmpty()
                ? Map.of()
                : userDirectoryPort.findUsersByIds(authUserIds);

        Instant now = clock.instant();
        Map<Long, Long> entregas30d = routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                deliveryPersonIds,
                RouteStatus.ENTREGADO,
                now.minus(30, ChronoUnit.DAYS));
        Map<Long, Long> cancelaciones7d = routeRepository.countRoutesByDeliveryPersonIdsAndStatusSince(
                deliveryPersonIds,
                RouteStatus.CANCELADO,
                now.minus(7, ChronoUnit.DAYS));
        Map<Long, Long> activeOrders = routeRepository.findActiveOrderIdsByDeliveryPersonIds(deliveryPersonIds);

        return persons.stream()
                .map(person -> toItemResponse(person, usersById, entregas30d, cancelaciones7d, activeOrders))
                .toList();
    }

    private SupportDeliveryPersonItemResponse toItemResponse(
            SupportDeliveryPersonView person,
            Map<Long, UserNameSummary> usersById,
            Map<Long, Long> entregas30d,
            Map<Long, Long> cancelaciones7d,
            Map<Long, Long> activeOrders) {
        Long authUserId = parseUserId(person.userId());
        UserNameSummary user = authUserId != null ? usersById.get(authUserId) : null;

        return new SupportDeliveryPersonItemResponse(
                person.id(),
                person.userId(),
                formatDisplayName(user),
                person.active() ? STATUS_ACTIVE : STATUS_BLOCKED,
                entregas30d.getOrDefault(person.id(), 0L),
                cancelaciones7d.getOrDefault(person.id(), 0L),
                activeOrders.get(person.id()));
    }

    static String formatDisplayName(UserNameSummary user) {
        if (user == null || user.name() == null || user.name().isBlank()) {
            return "";
        }
        String firstName = user.name().trim();
        String lastName = user.lastName() != null ? user.lastName().trim() : "";
        if (lastName.isEmpty()) {
            return firstName;
        }
        return firstName + " " + Character.toUpperCase(lastName.charAt(0)) + ".";
    }

    private static Long parseUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(userId.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
