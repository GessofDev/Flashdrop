package com.flashdrop.catalog.application.usecase;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.flashdrop.catalog.domain.exception.ResourceNotFoundException;
import com.flashdrop.catalog.domain.exception.RestaurantPauseConflictException;
import com.flashdrop.catalog.domain.model.*;
import com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.memory.*;

class SupportRestaurantUseCaseTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 2, 12, 0);
    private static final String REASON = "Incidente de operacion QA";
    private static final String ACTOR = "agent@example.test";
    private InMemoryRestaurantRepositoryAdapter restaurants;
    private InMemorySupportRestaurantRepositoryAdapter repository;
    private SupportRestaurantUseCase service;

    private SupportRestaurantUseCase at(LocalDateTime time) {
        ZoneId zone = ZoneId.of("America/Santiago");
        return new SupportRestaurantUseCase(restaurants, repository, Clock.fixed(time.atZone(zone).toInstant(), zone));
    }

    @BeforeEach
    void setUp() {
        restaurants = new InMemoryRestaurantRepositoryAdapter();
        repository = new InMemorySupportRestaurantRepositoryAdapter(restaurants);
        service = at(NOW);
    }

    @Test
    void pause_oneHour_closesImmediatelyAndExpiresAtExactBoundary() {
        Restaurant paused = service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString());
        assertThat(paused.isAcceptingOrders()).isTrue();
        assertThat(paused.isOpenAt(NOW)).isFalse();
        assertThat(paused.isOpenAt(NOW.plusHours(1).minusNanos(1))).isFalse();
        assertThat(paused.isOpenAt(NOW.plusHours(1))).isTrue();
        assertThat(repository.history(1L)).singleElement().satisfies(e -> {
            assertThat(e.actor()).isEqualTo(ACTOR);
            assertThat(e.pausedUntil()).isEqualTo(NOW.plusHours(1));
        });
    }

    @Test
    void pause_indefinite_ownerUpdatesNeverClearIt() {
        service.pause(1L, REASON, RestaurantPauseDuration.INDEFINITE, ACTOR, UUID.randomUUID().toString());
        restaurants.updateAcceptingOrders(1L, false);
        restaurants.updateAcceptingOrders(1L, true);
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))));
        restaurants.updateLocation(1L, new java.math.BigDecimal("-33"), new java.math.BigDecimal("-70"));
        restaurants.updateDeliveryRadius(1L, java.math.BigDecimal.TEN);
        restaurants.assignMerchant(1L, 2L);
        assertThat(service.get(1L).isPausedAt(NOW.plusYears(1))).isTrue();
        assertThat(service.get(1L).getPausedUntil()).isNull();
        assertThat(service.get(1L).getPauseReason()).isEqualTo(REASON);
    }

    @Test
    void resume_ownerSwitchAndScheduleRemainAuthoritative() {
        restaurants.updateAcceptingOrders(1L, false);
        service.pause(1L, REASON, RestaurantPauseDuration.INDEFINITE, ACTOR, UUID.randomUUID().toString());
        Restaurant resumed = service.resume(1L, REASON, ACTOR, UUID.randomUUID().toString());
        assertThat(resumed.isAcceptingOrders()).isFalse();
        assertThat(resumed.isOpenAt(NOW)).isFalse();
        assertThat(resumed.getPauseReason()).isNull();
        assertThat(repository.history(1L)).extracting(RestaurantPauseEvent::action).containsExactly("RESUME", "PAUSE");
        restaurants.updateAcceptingOrders(1L, true);
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))));
        assertThat(service.get(1L).isOpenAt(NOW)).isFalse();
    }

    @Test
    void untilClose_normalSchedule_usesClosing() {
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))));
        assertThat(service.pause(1L, REASON, RestaurantPauseDuration.UNTIL_CLOSE, ACTOR, UUID.randomUUID().toString()).getPausedUntil()).isEqualTo(NOW.withHour(18));
    }

    @Test
    void untilClose_sundayOvernight_endsMonday() {
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.SUNDAY, LocalTime.of(22, 0), LocalTime.of(2, 0))));
        assertThat(at(NOW.withHour(1)).pause(1L, REASON, RestaurantPauseDuration.UNTIL_CLOSE, ACTOR, UUID.randomUUID().toString()).getPausedUntil()).isEqualTo(NOW.withHour(2));
    }

    @Test
    void untilClose_todayOvernight_endsTomorrow() {
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(22, 0), LocalTime.of(2, 0))));
        assertThat(at(NOW.withHour(23)).pause(1L, REASON, RestaurantPauseDuration.UNTIL_CLOSE, ACTOR, UUID.randomUUID().toString()).getPausedUntil()).isEqualTo(NOW.plusDays(1).withHour(2));
    }

    @Test
    void untilClose_missingOrElapsedSchedule_rejectsWithoutAudit() {
        assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.UNTIL_CLOSE, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        restaurants.replaceHours(1L, List.of(new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0))));
        assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.UNTIL_CLOSE, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.history(1L)).isEmpty();
    }

    @Test
    void pauseAndResume_invalidState_returnConflictWithoutExtraEvents() {
        assertThatThrownBy(() -> service.resume(1L, REASON, ACTOR, UUID.randomUUID().toString())).isInstanceOf(RestaurantPauseConflictException.class);
        service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString());
        assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.INDEFINITE, ACTOR, UUID.randomUUID().toString())).isInstanceOf(RestaurantPauseConflictException.class);
        assertThatThrownBy(() -> at(NOW.plusHours(1)).resume(1L, REASON, ACTOR, UUID.randomUUID().toString())).isInstanceOf(RestaurantPauseConflictException.class);
        assertThat(repository.history(1L)).hasSize(1);
        at(NOW.plusHours(1)).pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString());
        assertThat(repository.history(1L)).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "corto", "<script>test</script>", "motivo con\u0001control"})
    void pause_invalidReason_rejects(String reason) {
        assertThatThrownBy(() -> service.pause(1L, reason, RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.history(1L)).isEmpty();
    }

    @Test
    void pause_invalidActorDurationAndLongReason_rejectsWithoutChanges() {
        assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, "not-an-email", UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.pause(1L, REASON, null, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.pause(1L, "x".repeat(501), RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.history(1L)).isEmpty();
    }

    @Test
    void queries_nameAndId_paginateAndValidate() {
        assertThat(service.search(" FLASH ", 0, 1).totalElements()).isEqualTo(1);
        assertThat(service.search("", 1, 1).items()).hasSize(1);
        assertThat(service.search("1", 0, 20).items()).extracting(Restaurant::getId).containsExactly(1L);
        assertThat(service.search("providencia", 0, 20).items()).isEmpty();
        assertThat(service.search("", 2, 1).items()).isEmpty();
        assertThatThrownBy(() -> service.search("", -1, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("", 0, 51)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("x".repeat(101), 0, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.get(999L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.pause(999L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, UUID.randomUUID().toString())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void idempotency_retryDoesNotExtendPauseOrDuplicateHistory() {
        String key = UUID.randomUUID().toString();
        service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, key);
        Restaurant retried = at(NOW.plusMinutes(30)).pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, key);
        assertThat(retried.getPausedUntil()).isEqualTo(NOW.plusHours(1));
        assertThat(repository.history(1L)).hasSize(1);
        assertThatThrownBy(() -> service.pause(2L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, key))
                .isInstanceOf(RestaurantPauseConflictException.class);
        assertThatThrownBy(() -> service.pause(1L, "Otro motivo diferente", RestaurantPauseDuration.ONE_HOUR, ACTOR, key))
                .isInstanceOf(RestaurantPauseConflictException.class);
    }

    @Test
    void idempotency_oldPauseRetryAfterResume_doesNotPauseAgain() {
        String pauseKey = UUID.randomUUID().toString();
        String resumeKey = UUID.randomUUID().toString();
        service.pause(1L, REASON, RestaurantPauseDuration.INDEFINITE, ACTOR, pauseKey);
        service.resume(1L, "Operacion normal restablecida", ACTOR, resumeKey);
        service.resume(1L, "Operacion normal restablecida", ACTOR, resumeKey);
        assertThat(service.pause(1L, REASON, RestaurantPauseDuration.INDEFINITE, ACTOR, pauseKey).getPauseReason()).isNull();
        assertThat(repository.history(1L)).hasSize(2);
        assertThat(repository.history(1L).getFirst().reason()).isEqualTo("Operacion normal restablecida");
    }

    @Test
    void requiredFields_missingKeyOrResumeReason_reject() {
        assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.resume(1L, null, ACTOR, UUID.randomUUID().toString())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void idempotency_keyFromAnotherStore_missingStore_returnsConflictNotNotFound() {
        service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, "used-key");
        assertThatThrownBy(() -> service.pause(999L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, "used-key"))
                .isInstanceOfSatisfying(RestaurantPauseConflictException.class, e -> assertThat(e.getRestaurant()).isNull());
        assertThatThrownBy(() -> service.resume(999L, REASON, ACTOR, "used-key"))
                .isInstanceOfSatisfying(RestaurantPauseConflictException.class, e -> assertThat(e.getRestaurant()).isNull());
        assertThat(repository.history(1L)).hasSize(1);
    }

    @Test
    void idempotency_oldPauseRetryAfterExpiry_doesNotPauseAgainOrDuplicateHistory() {
        service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, "expired-key");
        LocalDateTime later = NOW.plusHours(2);
        Restaurant retried = at(later).pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, "expired-key");
        assertThat(retried.isPausedAt(later)).isFalse();
        assertThat(retried.isOpenAt(later)).isTrue();
        assertThat(repository.history(1L)).hasSize(1);
    }

    @Test
    void idempotencyKey_blankOrTooLong_rejectsAndMaxLengthAccepted() {
        for (String key : new String[] {" ", "k".repeat(129)}) {
            assertThatThrownBy(() -> service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, key))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        service.pause(1L, REASON, RestaurantPauseDuration.ONE_HOUR, ACTOR, "k".repeat(128));
        assertThat(repository.history(1L)).hasSize(1);
    }

    @Test
    void pause_reasonWithLineBreaks_isAcceptedLikeAuthAndDelivery() {
        String reason = "Primera linea\r\nSegunda linea";
        assertThat(service.pause(1L, reason, RestaurantPauseDuration.ONE_HOUR, ACTOR, "lines").getPauseReason()).isEqualTo(reason);
    }
}
