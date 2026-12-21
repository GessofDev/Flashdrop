package com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.memory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import com.flashdrop.catalog.application.port.outbound.SupportRestaurantRepositoryPort;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;
import com.flashdrop.catalog.domain.model.RestaurantSearchPage;

@Repository
@Profile("local")
public class InMemorySupportRestaurantRepositoryAdapter implements SupportRestaurantRepositoryPort {
    private final InMemoryRestaurantRepositoryAdapter restaurants;
    private final List<RestaurantPauseEvent> events = new ArrayList<>();

    public InMemorySupportRestaurantRepositoryAdapter(InMemoryRestaurantRepositoryAdapter restaurants) {
        this.restaurants = restaurants;
    }

    @Override
    public RestaurantSearchPage search(String query, int page, int size) {
        var found = restaurants.findAll().stream().filter(r ->
                r.getName().toLowerCase(Locale.ROOT).contains(query)
                || r.getId().toString().equals(query))
                .sorted(Comparator.comparing(Restaurant::getName).thenComparing(Restaurant::getId)).toList();
        return new RestaurantSearchPage(found.stream().skip((long) page * size).limit(size).toList(), found.size());
    }

    @Override
    public Optional<Restaurant> findForUpdate(Long id) { return restaurants.findById(id); }

    @Override
    public synchronized Optional<RestaurantPauseEvent> findOperationForUpdate(UUID key) {
        return events.stream().filter(e -> e.idempotencyKey().equals(key)).findFirst();
    }

    @Override
    public void updatePause(Long id, LocalDateTime until, String reason) { restaurants.setSupportPause(id, until, reason); }

    @Override
    public synchronized void record(RestaurantPauseEvent event) {
        events.add(new RestaurantPauseEvent((long) events.size() + 1, event.restaurantId(), event.action(),
                event.actor(), event.occurredAt(), event.reason(), event.duration(), event.pausedUntil(), event.idempotencyKey()));
    }

    @Override
    public synchronized List<RestaurantPauseEvent> history(Long id) {
        return events.stream().filter(e -> e.restaurantId().equals(id))
                .sorted(Comparator.comparing(RestaurantPauseEvent::occurredAt).thenComparing(RestaurantPauseEvent::id).reversed())
                .toList();
    }
}
