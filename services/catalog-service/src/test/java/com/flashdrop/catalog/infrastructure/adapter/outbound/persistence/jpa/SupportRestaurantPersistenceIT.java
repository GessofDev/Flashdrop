package com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.flashdrop.catalog.application.usecase.SupportRestaurantUseCase;
import com.flashdrop.catalog.domain.model.RestaurantPauseDuration;

@DataJpaTest(properties = {"spring.config.import=", "spring.flyway.enabled=true",
        "spring.flyway.locations=classpath:db/migration", "spring.jpa.hibernate.ddl-auto=validate"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("postgres")
@Import({JpaRestaurantRepositoryAdapter.class, JpaSupportRestaurantRepositoryAdapter.class,
        SupportRestaurantUseCase.class, SupportRestaurantPersistenceIT.TimeConfig.class})
@Testcontainers(disabledWithoutDocker = true)
class SupportRestaurantPersistenceIT {
    @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @TestConfiguration
    static class TimeConfig {
        @Bean Clock clock() { return Clock.fixed(Instant.parse("2026-11-02T15:00:00Z"), ZoneId.of("America/Santiago")); }
    }
    @Autowired private SupportRestaurantUseCase support;
    @Autowired private JpaRestaurantRepositoryAdapter restaurants;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void pause_migrationPersistenceAndOwnerUpdates_preserveIndependentState() {
        jdbc.update("insert into restaurant (id, name, address) values (9001, 'Pause QA', 'Calle QA')");
        String key = "k".repeat(128);
        support.pause(9001L, "Incidente de operacion QA", RestaurantPauseDuration.ONE_HOUR, "agent@example.test", key);
        support.pause(9001L, "Incidente de operacion QA", RestaurantPauseDuration.ONE_HOUR, "agent@example.test", key);
        entityManager.clear();
        assertThat(restaurants.findById(9001L).orElseThrow().isOpenAt(LocalDateTime.of(2026, 11, 2, 12, 0))).isFalse();
        restaurants.updateAcceptingOrders(9001L, true);
        entityManager.flush();
        entityManager.clear();
        assertThat(restaurants.findById(9001L).orElseThrow().getPauseReason()).isEqualTo("Incidente de operacion QA");
        assertThat(support.history(9001L)).hasSize(1);
        assertThat(support.search("pause qa", 0, 1).totalElements()).isEqualTo(1);
    }

    @Test
    void resume_restoresOnlySupportColumnsAndPreservesHistory() {
        jdbc.update("insert into restaurant (id, name, accepting_orders) values (9002, 'Pause QA', false)");
        support.pause(9002L, "Incidente de operacion QA", RestaurantPauseDuration.INDEFINITE, "agent@example.test", UUID.randomUUID().toString());
        entityManager.clear();
        support.resume(9002L, "Operacion normal restablecida", "agent@example.test", UUID.randomUUID().toString());
        entityManager.clear();
        var store = restaurants.findById(9002L).orElseThrow();
        assertThat(store.getPauseReason()).isNull();
        assertThat(store.isAcceptingOrders()).isFalse();
        assertThat(support.history(9002L)).hasSize(2);
    }

    @Test
    void pauseEvent_deadlineNotMatchingDuration_isRejectedByConstraint() {
        jdbc.update("insert into restaurant (id, name) values (9004, 'Constraint QA')");
        String insert = "insert into restaurant_pause_events (restaurant_id, action, actor, occurred_at, reason,"
                + " duration, paused_until, idempotency_key) values (9004, 'PAUSE', 'agent@example.test', now(),"
                + " 'Incidente de operacion QA', ?, ?::timestamp, ?)";
        jdbc.update(insert, "INDEFINITE", null, "valid-indefinite");
        jdbc.update(insert, "ONE_HOUR", "2026-11-02 13:00:00", "valid-hour");
        jdbc.execute("savepoint before_invalid");
        for (String[] row : new String[][] {{"INDEFINITE", "2026-11-02 13:00:00"}, {"ONE_HOUR", null}, {"UNTIL_CLOSE", null}, {null, null}}) {
            assertThatThrownBy(() -> jdbc.update(insert, row[0], row[1], "invalid"))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            jdbc.execute("rollback to savepoint before_invalid");
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void pause_auditInsertFailure_rollsBackRestaurantChange() {
        jdbc.update("insert into restaurant (id, name) values (9003, 'Rollback QA')");
        jdbc.execute("alter table restaurant_pause_events add constraint qa_reject_actor check (actor <> 'fail@example.test')");
        try {
            assertThatThrownBy(() -> support.pause(9003L, "Incidente de operacion QA",
                    RestaurantPauseDuration.ONE_HOUR, "fail@example.test", UUID.randomUUID().toString()))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            assertThat(jdbc.queryForObject("select pause_reason from restaurant where id = 9003", String.class)).isNull();
            assertThat(jdbc.queryForObject("select count(*) from restaurant_pause_events where restaurant_id = 9003", Long.class)).isZero();
        } finally {
            jdbc.execute("alter table restaurant_pause_events drop constraint qa_reject_actor");
            jdbc.update("delete from restaurant_pause_events where restaurant_id = 9003");
            jdbc.update("delete from restaurant where id = 9003");
        }
    }
}
