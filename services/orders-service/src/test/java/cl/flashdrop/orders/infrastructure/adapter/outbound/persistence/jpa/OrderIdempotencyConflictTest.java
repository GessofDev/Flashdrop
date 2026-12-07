package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.exception.DuplicateOrderRequestException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderDeliveryCodeAttemptRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderItemRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderIdempotencyConflictTest {

    @Mock private SpringDataOrderRepository orders;
    @Mock private SpringDataOrderItemRepository items;
    @Mock private SpringDataOrderDeliveryCodeAttemptRepository attempts;
    private JpaOrderRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new JpaOrderRepositoryAdapter(orders, items, attempts);
    }

    private Order newOrder() {
        return Order.builder().clientId(IdConverter.toUuid(1L)).restaurantId(IdConverter.toUuid(2L))
                .status(OrderStatus.PENDIENTE_PAGO).paymentMethod(PaymentMethod.TARJETA).idempotencyKey("race")
                .build();
    }

    private DataIntegrityViolationException conflict(String constraint, String state) {
        return new DataIntegrityViolationException("constraint violation",
                new ConstraintViolationException("constraint violation", new SQLException("conflict", state), constraint));
    }

    @Test
    void save_newOrderWithIdempotencyCollision_translatesOnlyExpectedUniqueViolation() {
        var original = conflict("uq_orders_client_idempotency", "23505");
        when(orders.save(any())).thenThrow(original);

        var failure = assertThrows(DuplicateOrderRequestException.class, () -> adapter.save(newOrder()));

        assertSame(original, failure.getCause());
        verifyNoInteractions(items, attempts);
    }

    @ParameterizedTest
    @CsvSource({"fk_orders_client,23503", "another_unique_key,23505", "uq_orders_client_idempotency,23514"})
    void save_otherIntegrityViolation_preservesOriginalFailure(String constraint, String state) {
        var original = conflict(constraint, state);
        when(orders.save(any())).thenThrow(original);

        assertSame(original, assertThrows(DataIntegrityViolationException.class, () -> adapter.save(newOrder())));
        verifyNoInteractions(items, attempts);
    }

    @Test
    void save_existingOrderWithCollision_doesNotTreatUpdateAsCreationReplay() {
        var original = conflict("uq_orders_client_idempotency", "23505");
        when(orders.save(any())).thenThrow(original);
        Order order = Order.builder().id(IdConverter.toUuid(5L)).clientId(IdConverter.toUuid(1L))
                .restaurantId(IdConverter.toUuid(2L)).status(OrderStatus.PENDIENTE_PAGO)
                .paymentMethod(PaymentMethod.TARJETA).idempotencyKey("race").build();

        assertSame(original, assertThrows(DataIntegrityViolationException.class, () -> adapter.save(order)));
    }

    @Test
    void save_integrityFailureWithoutConstraintDetails_isNotTranslated() {
        var original = new DataIntegrityViolationException("unknown integrity violation");
        when(orders.save(any())).thenThrow(original);

        assertSame(original, assertThrows(DataIntegrityViolationException.class, () -> adapter.save(newOrder())));
    }
}
