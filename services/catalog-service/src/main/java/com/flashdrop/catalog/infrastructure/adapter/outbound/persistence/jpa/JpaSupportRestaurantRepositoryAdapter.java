package com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.flashdrop.catalog.application.port.outbound.SupportRestaurantRepositoryPort;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;
import com.flashdrop.catalog.domain.model.RestaurantSearchPage;
import com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa.entity.RestaurantEntity;
import com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataRestaurantRepository;

@Repository
@Profile("postgres")
public class JpaSupportRestaurantRepositoryAdapter implements SupportRestaurantRepositoryPort {
    private final SpringDataRestaurantRepository restaurants;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;

    public JpaSupportRestaurantRepositoryAdapter(SpringDataRestaurantRepository restaurants, JdbcTemplate jdbc,
            EntityManager entityManager) {
        this.restaurants = restaurants;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
    }

    @Override
    public RestaurantSearchPage search(String query, int page, int size) {
        var found = restaurants.searchSupport(query, PageRequest.of(page, size));
        return new RestaurantSearchPage(found.getContent().stream().map(RestaurantEntity::toDomain).toList(),
                found.getTotalElements());
    }

    @Override
    public Optional<Restaurant> findForUpdate(Long id) {
        return restaurants.findForSupportUpdate(id).map(RestaurantEntity::toDomain);
    }

    @Override
    public Optional<RestaurantPauseEvent> findOperationForUpdate(UUID key) {
        // Serialize retries across JVMs, including reuse against a different restaurant.
        jdbc.query("select pg_advisory_xact_lock(?)", (org.springframework.jdbc.core.RowCallbackHandler) row -> { },
                key.getMostSignificantBits() ^ key.getLeastSignificantBits());
        return jdbc.query("select * from restaurant_pause_events where idempotency_key = ?",
                (row, index) -> event(row), key).stream().findFirst();
    }

    @Override
    public void updatePause(Long id, LocalDateTime until, String reason) {
        jdbc.update("update restaurant set paused_until = ?, pause_reason = ? where id = ?", until, reason, id);
        restaurants.findById(id).ifPresent(entityManager::refresh);
    }

    @Override
    public void record(RestaurantPauseEvent event) {
        jdbc.update("""
                insert into restaurant_pause_events
                    (restaurant_id, action, actor, occurred_at, reason, duration, paused_until, idempotency_key)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, event.restaurantId(), event.action(), event.actor(), event.occurredAt(), event.reason(),
                event.duration() == null ? null : event.duration().name(), event.pausedUntil(), event.idempotencyKey());
    }

    @Override
    public List<RestaurantPauseEvent> history(Long id) {
        return jdbc.query("""
                select * from restaurant_pause_events where restaurant_id = ? order by occurred_at desc, id desc
                """, (row, index) -> event(row), id);
    }

    private RestaurantPauseEvent event(java.sql.ResultSet row) throws java.sql.SQLException {
        return new RestaurantPauseEvent(row.getLong("id"), row.getLong("restaurant_id"),
                row.getString("action"), row.getString("actor"), row.getObject("occurred_at", LocalDateTime.class),
                row.getString("reason"), row.getString("duration") == null ? null
                        : RestaurantPauseDuration.valueOf(row.getString("duration")),
                row.getObject("paused_until", LocalDateTime.class), row.getObject("idempotency_key", UUID.class));
    }
}
