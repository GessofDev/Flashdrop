package com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.delivery.application.usecase.ClaimDeliveryOrdersUseCaseImpl;
import com.flashdrop.delivery.application.usecase.GetDeliveryPersonRatingStatsUseCase;
import com.flashdrop.delivery.application.dto.ClaimDeliveryRequest;
import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.InternalOrdersClientPort;
import com.flashdrop.delivery.application.port.outbound.OrderServicePort;
import com.flashdrop.delivery.domain.exception.OrderClaimFailedException;
import com.flashdrop.delivery.domain.exception.RouteAlreadyAssignedException;
import com.flashdrop.delivery.domain.model.DeliveryPerson;
import com.flashdrop.delivery.domain.valueobjects.RatingSummary;
import com.flashdrop.delivery.infrastructure.adapter.outbound.persistence.jpa.entity.DeliveryRouteJpaEntity;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=10000",
        "delivery.claim.delegate-to-orders.enabled=true"
})
@ActiveProfiles("delivery")
@Testcontainers(disabledWithoutDocker = true)
class ClaimDeliveryCoordinationIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("internal.api.key", () -> "test-internal-key");
        registry.add("auth.jwks-uri", () -> "http://localhost:1/jwks.json");
        registry.add("auth.issuer", () -> "flashdrop-auth");
    }

    private final ClaimDeliveryOrdersUseCaseImpl useCase;
    private final DeliveryPersonRepository people;
    private final JpaDeliveryRouteRepository routes;
    private final HikariDataSource dataSource;
    @MockBean OrderServicePort orderService;
    @MockBean InternalOrdersClientPort ordersClient;
    @MockBean GetDeliveryPersonRatingStatsUseCase ratings;

    @Autowired
    ClaimDeliveryCoordinationIT(ClaimDeliveryOrdersUseCaseImpl useCase, DeliveryPersonRepository people,
                                JpaDeliveryRouteRepository routes, HikariDataSource dataSource) {
        this.useCase = useCase;
        this.people = people;
        this.routes = routes;
        this.dataSource = dataSource;
    }

    @BeforeEach
    void prepare() {
        when(ratings.executeForUserId(any())).thenReturn(RatingSummary.none());
        when(orderService.areOrdersFromSameRestaurant(any())).thenReturn(true);
        when(orderService.getOrdersByIds(any())).thenAnswer(call -> {
            List<Long> ids = call.getArgument(0);
            return ids.stream().map(id -> new OrderServicePort.OrderInfo(
                    id, 2L, "Synthetic pickup", "Synthetic address", "FD-" + id)).toList();
        });
    }

    private DeliveryPerson person(String userId) {
        return people.save(new DeliveryPerson(null, userId, null, Instant.now()));
    }

    private void route(long orderId) {
        routes.save(new DeliveryRouteJpaEntity(null, orderId, "Synthetic pickup", "Synthetic address",
                BigDecimal.ONE, 10, "Listo para retiro", Instant.now()));
    }

    @Test
    void callback_poolOccupiedByClaims_waitsForAConnection() throws Exception {
        DeliveryPerson courier = person("pool-regression");
        // Reproduce the resource cycle: claims keep both connections while
        // Orders calls Delivery to resolve a courier using a third connection.
        try (var executor = Executors.newSingleThreadExecutor();
             Connection first = dataSource.getConnection();
             Connection second = dataSource.getConnection()) {
            var callback = executor.submit(() -> people.findByUserId(courier.getUserId()).orElseThrow());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (dataSource.getHikariPoolMXBean().getThreadsAwaitingConnection() == 0
                    && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertThat(dataSource.getHikariPoolMXBean().getThreadsAwaitingConnection()).isEqualTo(1);
            assertThatThrownBy(() -> callback.get(100, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            first.close();
            assertThat(callback.get(5, TimeUnit.SECONDS).getId()).isEqualTo(courier.getId());
        }
    }

    @Test
    void claim_tenCouriersWithTwoConnections_oneWinnerAndNineConflicts() throws Exception {
        long orderId = 92001L;
        route(orderId);
        List<DeliveryPerson> couriers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            couriers.add(person(Long.toString(93000L + i)));
        }
        AtomicInteger delegated = new AtomicInteger();
        doAnswer(call -> {
            Long userId = call.getArgument(0);
            Long courierId = call.getArgument(1);
            assertThat(couriers).anySatisfy(courier -> {
                assertThat(courier.getUserId()).isEqualTo(userId.toString());
                assertThat(courier.getId()).isEqualTo(courierId);
            });
            delegated.incrementAndGet();
            return null;
        }).when(ordersClient).claimOrders(anyLong(), anyLong(), any());

        CountDownLatch start = new CountDownLatch(1);
        int winners = 0;
        int conflicts = 0;
        try (var executor = Executors.newFixedThreadPool(10)) {
            var results = couriers.stream().map(courier -> executor.submit(() -> {
                start.await();
                try {
                    useCase.execute(Long.valueOf(courier.getUserId()), new ClaimDeliveryRequest(List.of(orderId)));
                    return 201;
                } catch (RouteAlreadyAssignedException expected) {
                    return 409;
                }
            })).toList();
            start.countDown();
            for (var result : results) {
                int status = result.get(15, TimeUnit.SECONDS);
                if (status == 201) winners++;
                if (status == 409) conflicts++;
            }
        }
        assertThat(winners).isEqualTo(1);
        assertThat(conflicts).isEqualTo(9);
        assertThat(delegated.get()).isEqualTo(1);
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId()).isNotNull();
    }

    @Test
    void claim_responseLostAfterRemoteCommit_retryRepairsRolledBackRoute() {
        long orderId = 92002L;
        DeliveryPerson courier = person("94000");
        route(orderId);
        AtomicReference<Long> remoteOwner = new AtomicReference<>();
        AtomicBoolean loseFirstResponse = new AtomicBoolean(true);
        AtomicInteger remoteAssignments = new AtomicInteger();
        doAnswer(call -> {
            Long id = call.getArgument(1);
            if (remoteOwner.compareAndSet(null, id)) {
                remoteAssignments.incrementAndGet();
            }
            assertThat(remoteOwner.get()).isEqualTo(id);
            if (loseFirstResponse.getAndSet(false)) {
                throw new OrderClaimFailedException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated lost response");
            }
            return null;
        }).when(ordersClient).claimOrders(anyLong(), anyLong(), any());

        ClaimDeliveryRequest request = new ClaimDeliveryRequest(List.of(orderId));
        assertThatThrownBy(() -> useCase.execute(94000L, request))
                .isInstanceOf(OrderClaimFailedException.class);
        assertThat(remoteOwner.get()).isEqualTo(courier.getId());
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId()).isNull();

        useCase.execute(94000L, request);
        // A second replay also succeeds after Delivery itself committed.
        useCase.execute(94000L, request);
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId())
                .isEqualTo(remoteOwner.get());
        assertThat(remoteAssignments.get()).isEqualTo(1);
    }

    @Test
    void claim_remoteCommitAfterTimeout_onlyOriginalCourierCanRecover() {
        long orderId = 92003L;
        DeliveryPerson owner = person("95000");
        person("95001");
        route(orderId);
        AtomicReference<Long> remoteOwner = new AtomicReference<>();
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(call -> {
            Long courierId = call.getArgument(1);
            if (first.getAndSet(false)) {
                throw new OrderClaimFailedException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated timeout");
            }
            if (!courierId.equals(remoteOwner.get())) {
                throw new OrderClaimFailedException(HttpStatus.CONFLICT, "Already claimed by another courier");
            }
            return null;
        }).when(ordersClient).claimOrders(anyLong(), anyLong(), any());
        ClaimDeliveryRequest request = new ClaimDeliveryRequest(List.of(orderId));

        assertThatThrownBy(() -> useCase.execute(95000L, request))
                .isInstanceOf(OrderClaimFailedException.class);
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId()).isNull();
        // Orders finishes only after Delivery has returned 503 and rolled back.
        remoteOwner.set(owner.getId());

        assertThatThrownBy(() -> useCase.execute(95001L, request))
                .isInstanceOfSatisfying(OrderClaimFailedException.class,
                        failure -> assertThat(failure.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId()).isNull();
        useCase.execute(95000L, request);
        assertThat(routes.findByOrderId(orderId).orElseThrow().getDeliveryPersonId()).isEqualTo(owner.getId());
    }
}
