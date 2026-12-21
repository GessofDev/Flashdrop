package com.flashdrop.catalog.application.usecase;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.flashdrop.catalog.application.port.outbound.RestaurantRepositoryPort;
import com.flashdrop.catalog.application.port.outbound.SupportRestaurantRepositoryPort;
import com.flashdrop.catalog.domain.exception.ResourceNotFoundException;
import com.flashdrop.catalog.domain.exception.RestaurantPauseConflictException;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;
import com.flashdrop.catalog.domain.model.RestaurantSearchPage;

@Service
@Profile({"postgres", "local"})
public class SupportRestaurantUseCase {
    private static final Pattern FORBIDDEN = Pattern.compile("[<>\\x00-\\x08\\x0B-\\x1F\\x7F-\\x9F]");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s\\p{Cntrl}@<>]+@[^\\s\\p{Cntrl}@<>]+\\.[^\\s\\p{Cntrl}@<>]+$");
    private final RestaurantRepositoryPort restaurants;
    private final SupportRestaurantRepositoryPort support;
    private final Clock clock;

    public SupportRestaurantUseCase(RestaurantRepositoryPort restaurants, SupportRestaurantRepositoryPort support, Clock clock) {
        this.restaurants = restaurants;
        this.support = support;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RestaurantSearchPage search(String query, int page, int size) {
        if (page < 0 || page > 100000 || size < 1 || size > 50) {
            throw new IllegalArgumentException("page debe estar entre 0 y 100000; size entre 1 y 50");
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100 || FORBIDDEN.matcher(q).find()) {
            throw new IllegalArgumentException("La busqueda no puede superar 100 caracteres ni contener marcas o controles");
        }
        return support.search(q, page, size);
    }

    public Restaurant get(Long id) {
        return restaurants.findById(id).orElseThrow(() -> notFound(id));
    }

    public List<RestaurantPauseEvent> history(Long id) { return support.history(id); }

    @Transactional
    public Restaurant pause(Long id, String reason, RestaurantPauseDuration duration, String actor, UUID key) {
        String cleanReason = reason(reason);
        String cleanActor = actor(actor);
        if (duration == null) throw new IllegalArgumentException("La duracion es obligatoria");
        if (key == null) throw new IllegalArgumentException("Idempotency-Key debe ser un UUID");
        var previous = support.findOperationForUpdate(key);
        Restaurant store = support.findForUpdate(id).orElseThrow(() -> notFound(id));
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        if (previous.isPresent()) return replay(previous.get(), store, now, "PAUSE", cleanReason, duration, cleanActor);
        if (store.isPausedAt(now)) throw new RestaurantPauseConflictException("El local ya esta pausado por soporte", store, now);
        LocalDateTime until = switch (duration) {
            case ONE_HOUR -> now.plusHours(1);
            case INDEFINITE -> null;
            case UNTIL_CLOSE -> closing(store, now);
        };
        support.updatePause(id, until, cleanReason);
        support.record(new RestaurantPauseEvent(null, id, "PAUSE", cleanActor, now, cleanReason, duration, until, key));
        return store.withPause(until, cleanReason);
    }

    @Transactional
    public Restaurant resume(Long id, String reason, String actor, UUID key) {
        String cleanReason = reason(reason);
        String cleanActor = actor(actor);
        if (key == null) throw new IllegalArgumentException("Idempotency-Key debe ser un UUID");
        var previous = support.findOperationForUpdate(key);
        Restaurant store = support.findForUpdate(id).orElseThrow(() -> notFound(id));
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
        if (previous.isPresent()) return replay(previous.get(), store, now, "RESUME", cleanReason, null, cleanActor);
        if (!store.isPausedAt(now)) throw new RestaurantPauseConflictException("El local no tiene una pausa vigente", store, now);
        support.updatePause(id, null, null);
        support.record(new RestaurantPauseEvent(null, id, "RESUME", cleanActor, now, cleanReason, null, null, key));
        return store.withPause(null, null);
    }

    private Restaurant replay(RestaurantPauseEvent event, Restaurant store, LocalDateTime now,
            String action, String reason, RestaurantPauseDuration duration, String actor) {
        if (!event.restaurantId().equals(store.getId()) || !event.action().equals(action)
                || !event.reason().equals(reason) || event.duration() != duration || !event.actor().equals(actor)) {
            throw new RestaurantPauseConflictException("Idempotency-Key ya se uso con otra solicitud", store, now);
        }
        return store;
    }

    private LocalDateTime closing(Restaurant store, LocalDateTime now) {
        // Include yesterday's overnight shift and today's upcoming shifts, not an invented midnight.
        return java.util.stream.Stream.of(now.toLocalDate().minusDays(1), now.toLocalDate())
                .flatMap(day -> store.getHours().stream().filter(h -> h.day() == day.getDayOfWeek())
                        .map(h -> day.atTime(h.closesAt()).plusDays(h.closesAt().isBefore(h.opensAt()) ? 1 : 0)))
                .filter(end -> end.isAfter(now)).min(LocalDateTime::compareTo)
                .orElseThrow(() -> new IllegalArgumentException("No hay un cierre proximo configurado; usa ONE_HOUR o INDEFINITE"));
    }

    private static String reason(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() < 10 || value.length() > 500 || FORBIDDEN.matcher(value).find()) {
            throw new IllegalArgumentException("El motivo debe tener de 10 a 500 caracteres, sin HTML ni controles");
        }
        return value;
    }

    private static String actor(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || !EMAIL.matcher(value).matches()) {
            throw new IllegalArgumentException("X-Support-Actor debe ser el correo de quien hace la accion");
        }
        return value;
    }

    private static ResourceNotFoundException notFound(Long id) {
        return new ResourceNotFoundException("Restaurant not found with id: " + id);
    }
}
