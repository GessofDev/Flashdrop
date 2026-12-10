package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.application.usecase.ClaimDeliveryOrdersUseCase;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.ClientEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataClientRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderDeliveryCodeAttemptRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderItemRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ResolvedClaimConcurrencyIT extends PostgresIntegrationTestSupport {

    private final SpringDataOrderRepository orders;
    private final SpringDataOrderItemRepository items;
    private final SpringDataOrderDeliveryCodeAttemptRepository attempts;
    private final SpringDataClientRepository clients;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    ResolvedClaimConcurrencyIT(SpringDataOrderRepository orders, SpringDataOrderItemRepository items,
                               SpringDataOrderDeliveryCodeAttemptRepository attempts,
                               SpringDataClientRepository clients, PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.items = items;
        this.attempts = attempts;
        this.clients = clients;
        this.transactionManager = transactionManager;
    }

    @Test
    void resolvedClaim_tenCouriers_oneWinnerAndIdempotentReplayWithoutCallbacks() throws Exception {
        ClientEntity client = clients.save(ClientEntity.builder()
                .userId(System.nanoTime()).createdAt(OffsetDateTime.now()).build());
        OrderEntity order = orders.save(OrderEntity.builder()
                .clientId(client.getId()).restaurantId(7L).status("Listo para retiro")
                .address("Synthetic address").subtotal(BigDecimal.valueOf(1000)).deliveryFee(BigDecimal.valueOf(2500))
                .total(BigDecimal.valueOf(3500)).paymentMethod("Tarjeta").createdAt(OffsetDateTime.now())
                .build());
        DeliveryPort delivery = mock(DeliveryPort.class);
        var useCase = new ClaimDeliveryOrdersUseCase(new JpaOrderRepositoryAdapter(orders, items, attempts), delivery);
        ReflectionTestUtils.setField(useCase, "maxClaimPerRoute", 3);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        try (var executor = Executors.newFixedThreadPool(10)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                long courierId = 200L + i;
                results.add(executor.submit(() -> {
                    start.await();
                    try {
                        tx.executeWithoutResult(status -> useCase.executeForDelivery(
                                IdConverter.toUuid(courierId), List.of(IdConverter.toUuid(order.getId()))));
                        return 201;
                    } catch (OrderDomainException expected) {
                        return 409;
                    }
                }));
            }
            start.countDown();
            int winners = 0;
            int conflicts = 0;
            for (Future<Integer> result : results) {
                int code = result.get(15, TimeUnit.SECONDS);
                if (code == 201) winners++;
                if (code == 409) conflicts++;
            }
            assertEquals(1, winners);
            assertEquals(9, conflicts);
            Long winner = orders.findById(order.getId()).orElseThrow().getDeliveryId();
            tx.executeWithoutResult(status -> useCase.executeForDelivery(
                    IdConverter.toUuid(winner), List.of(IdConverter.toUuid(order.getId()))));
            assertEquals(winner, orders.findById(order.getId()).orElseThrow().getDeliveryId());
            assertEquals("Listo para retiro", orders.findById(order.getId()).orElseThrow().getStatus());
            verifyNoInteractions(delivery);
        } finally {
            orders.deleteById(order.getId());
            clients.deleteById(client.getId());
        }
    }
}
