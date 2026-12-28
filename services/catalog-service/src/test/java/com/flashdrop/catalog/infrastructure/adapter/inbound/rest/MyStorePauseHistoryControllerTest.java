package com.flashdrop.catalog.infrastructure.adapter.inbound.rest;

import com.flashdrop.catalog.application.port.outbound.SupportRestaurantRepositoryPort;
import com.flashdrop.catalog.application.usecase.StoreContextResolver;
import com.flashdrop.catalog.domain.exception.OwnershipAccessDeniedException;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.RestaurantPauseHistoryItemResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MyStorePauseHistoryControllerTest {

    @Mock private StoreContextResolver storeContextResolver;
    @Mock private SupportRestaurantRepositoryPort supportRestaurantRepository;

    private MyStorePauseHistoryController controller;

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        controller = new MyStorePauseHistoryController(storeContextResolver, supportRestaurantRepository, FIXED_CLOCK);
    }

    @Test
    void getPauseEvents_filtersByDateRangeAndOmitsActor() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("2").build();
        Restaurant restaurant = mock(Restaurant.class);
        when(restaurant.getId()).thenReturn(7L);
        when(storeContextResolver.resolveOperableStores(2L)).thenReturn(List.of(restaurant));

        RestaurantPauseEvent inside = new RestaurantPauseEvent(
                1L, 7L, "PAUSE", "operator@flashdrop.cl",
                LocalDateTime.of(2026, 12, 10, 12, 0),
                "High kitchen demand", RestaurantPauseDuration.ONE_HOUR,
                LocalDateTime.of(2026, 12, 10, 13, 0), "k1");
        RestaurantPauseEvent outside = new RestaurantPauseEvent(
                2L, 7L, "RESUME", "operator@flashdrop.cl",
                LocalDateTime.of(2026, 11, 1, 12, 0),
                "Reopened after maintenance", null, null, "k2");
        when(supportRestaurantRepository.history(7L)).thenReturn(List.of(inside, outside));

        List<RestaurantPauseHistoryItemResponse> result = controller.getPauseEvents(
                jwt, 7L,
                OffsetDateTime.parse("2026-12-01T00:00:00Z"),
                OffsetDateTime.parse("2026-12-31T23:59:59Z"));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).action()).isEqualTo("PAUSE");
        assertThat(result.get(0).duration()).isEqualTo("ONE_HOUR");
        assertThat(result.get(0).reason()).isEqualTo("High kitchen demand");
        assertThat(RestaurantPauseHistoryItemResponse.class.getRecordComponents())
                .noneMatch(c -> c.getName().equals("actor"));
    }

    @Test
    void getPauseEvents_forForeignRestaurant_throwsOwnershipDenied() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("2").build();
        when(storeContextResolver.resolveOperableStores(2L)).thenReturn(List.of());

        assertThatThrownBy(() -> controller.getPauseEvents(jwt, 99L, null, null))
                .isInstanceOf(OwnershipAccessDeniedException.class);
    }
}
