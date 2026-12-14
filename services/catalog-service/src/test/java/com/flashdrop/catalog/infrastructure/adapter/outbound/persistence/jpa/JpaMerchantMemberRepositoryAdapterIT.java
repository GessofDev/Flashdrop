package com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Dueno de cada marca contra un PostgreSQL real. */
@DataJpaTest(properties = {
        "spring.config.import=",
        "spring.flyway.enabled=true",
        "spring.flyway.locations=classpath:db/migration",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("postgres")
@Import(JpaMerchantMemberRepositoryAdapter.class)
@Testcontainers(disabledWithoutDocker = true)
class JpaMerchantMemberRepositoryAdapterIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private JpaMerchantMemberRepositoryAdapter members;

    @Autowired
    private JdbcTemplate jdbc;

    private void merchant(long id) {
        jdbc.update("insert into merchants (id, name) values (?, ?)", id, "Marca " + id);
    }

    private void member(long merchantId, long userId, String role, String createdAt) {
        jdbc.update("insert into merchant_members (merchant_id, user_id, role, created_at) values (?, ?, ?, ?::timestamp)",
                merchantId, userId, role, createdAt);
    }

    @Test
    void findOwnerUserIds_returnsTheOldestOwnerAndSkipsStaff() {
        merchant(9001);
        merchant(9002);
        merchant(9003);
        member(9001, 20, "DUEÑO", "2026-02-01 00:00:00");
        member(9001, 10, "DUEÑO", "2026-01-01 00:00:00");
        member(9002, 30, "ENCARGADO", "2026-01-01 00:00:00");

        assertThat(members.findOwnerUserIds(List.of(9001L, 9002L, 9003L))).containsExactly(Map.entry(9001L, 10L));
        assertThat(members.findOwnerUserIds(List.of())).isEmpty();
    }
}
