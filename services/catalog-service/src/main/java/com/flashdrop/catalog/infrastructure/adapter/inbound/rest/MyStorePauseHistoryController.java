package com.flashdrop.catalog.infrastructure.adapter.inbound.rest;

import com.flashdrop.catalog.application.port.outbound.SupportRestaurantRepositoryPort;
import com.flashdrop.catalog.application.usecase.StoreContextResolver;
import com.flashdrop.catalog.domain.exception.OwnershipAccessDeniedException;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.RestaurantPauseHistoryItemResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Restaurant-facing pause history endpoint backed by {@code restaurant_pause_events}.
 * Strips internal support operator identity ({@code actor}) from every returned item.
 */
@RestController
@RequestMapping("/api/catalog/my/restaurants")
public class MyStorePauseHistoryController {

    private final StoreContextResolver storeContextResolver;
    private final SupportRestaurantRepositoryPort supportRestaurantRepository;
    private final Clock clock;

    public MyStorePauseHistoryController(
            StoreContextResolver storeContextResolver,
            SupportRestaurantRepositoryPort supportRestaurantRepository,
            Clock clock) {
        this.storeContextResolver = storeContextResolver;
        this.supportRestaurantRepository = supportRestaurantRepository;
        this.clock = clock;
    }

    @GetMapping("/{id}/pause-events")
    public List<RestaurantPauseHistoryItemResponse> getPauseEvents(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("id") Long restaurantId,
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        Long userId = parseUserId(jwt);
        List<Restaurant> operable = storeContextResolver.resolveOperableStores(userId);
        boolean ownsRestaurant = operable.stream().anyMatch(r -> restaurantId.equals(r.getId()));
        if (!ownsRestaurant) {
            throw new OwnershipAccessDeniedException("No tienes permiso para consultar este restaurante");
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must be strictly before 'to'");
        }

        ZoneId zone = clock.getZone();
        Instant fromInstant = from == null ? null : from.toInstant();
        Instant toInstant = to == null ? null : to.toInstant();

        return supportRestaurantRepository.history(restaurantId).stream()
                .map(event -> RestaurantPauseHistoryItemResponse.fromDomain(event, zone))
                .filter(item -> fromInstant == null
                        || (item.occurredAt() != null && !item.occurredAt().isBefore(fromInstant)))
                .filter(item -> toInstant == null
                        || (item.occurredAt() != null && !item.occurredAt().isAfter(toInstant)))
                .toList();
    }

    private static Long parseUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new OwnershipAccessDeniedException("El identificador del usuario autenticado no es valido");
        }
        try {
            return Long.valueOf(jwt.getSubject());
        } catch (NumberFormatException exception) {
            throw new OwnershipAccessDeniedException("El identificador del usuario autenticado no es valido");
        }
    }
}
