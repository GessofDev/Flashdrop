package com.flashdrop.catalog.infrastructure.adapter.inbound.rest;

import java.time.Clock;
import java.time.ZonedDateTime;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.flashdrop.catalog.application.usecase.SupportRestaurantUseCase;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.OpeningHoursDto;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.PauseRestaurantRequest;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.RestaurantPauseEventResponse;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.ResumeRestaurantRequest;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.SupportRestaurantDetail;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.SupportRestaurantPage;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.SupportRestaurantSummary;

@RestController
@Profile({"postgres", "local"})
@RequestMapping("/api/internal/support/restaurants")
public class InternalSupportRestaurantController {
    private final SupportRestaurantUseCase support;
    private final Clock clock;

    public InternalSupportRestaurantController(SupportRestaurantUseCase support, Clock clock) {
        this.support = support;
        this.clock = clock;
    }

    @GetMapping
    public SupportRestaurantPage list(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var found = support.search(q, page, size);
        ZonedDateTime now = ZonedDateTime.now(clock);
        return new SupportRestaurantPage(found.items().stream().map(r -> SupportRestaurantSummary.fromDomain(r, now)).toList(),
                page, size, found.totalElements(), (found.totalElements() + size - 1) / size);
    }

    @GetMapping("/{id}")
    public SupportRestaurantDetail detail(@PathVariable Long id) { return detail(support.get(id)); }

    @PostMapping("/{id}/pause")
    public SupportRestaurantDetail pause(@PathVariable Long id, @RequestBody PauseRestaurantRequest request,
            @RequestHeader(value = "X-Support-Actor", required = false) String actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return detail(support.pause(id, request.reason(), request.duration(), actor, key));
    }

    @PostMapping("/{id}/resume")
    public SupportRestaurantDetail resume(@PathVariable Long id, @RequestBody ResumeRestaurantRequest request,
            @RequestHeader(value = "X-Support-Actor", required = false) String actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return detail(support.resume(id, request.reason(), actor, key));
    }

    private SupportRestaurantDetail detail(Restaurant store) {
        return new SupportRestaurantDetail(SupportRestaurantSummary.fromDomain(store, ZonedDateTime.now(clock)),
                store.getHours().stream().map(OpeningHoursDto::fromDomain).toList(), support.history(store.getId()).stream()
                        .map(event -> RestaurantPauseEventResponse.fromDomain(event, clock.getZone())).toList());
    }
}
