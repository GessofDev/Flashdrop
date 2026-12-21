package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.application.usecase.ReleaseAssignedOrderUseCase;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Validacion de entrada y 404. Los estados, reintentos y concurrencia se prueban contra PostgreSQL real. */
class SupportReleaseOrderUseCaseTest {

    private static final UUID ORDER = new UUID(0L, 41L);
    private static final UUID COURIER = new UUID(0L, 3L);
    private static final String REASON = "Repartidor bloqueado por soporte";

    private final OrderRepositoryPort orders = mock(OrderRepositoryPort.class);
    private final DeliveryPort delivery = mock(DeliveryPort.class);
    private final DeliveryOperationRepositoryPort operations = mock(DeliveryOperationRepositoryPort.class);
    private final ReleaseAssignedOrderUseCase release = mock(ReleaseAssignedOrderUseCase.class);
    private final SupportReleaseOrderUseCase useCase = new SupportReleaseOrderUseCase(orders, delivery, operations,
            release, TransactionOperations.withoutTransaction(),
            Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC));

    private void assertInvalid(String actor, String key, String reason) {
        assertThrows(TicketValidationException.class, () -> useCase.execute(ORDER, COURIER, actor, key, reason));
        verifyNoInteractions(orders, delivery, operations, release);
    }

    @Test
    void sinActorOConActorQueNoEsCorreo_es400() {
        assertInvalid(null, "k", REASON);
        assertInvalid("  ", "k", REASON);
        assertInvalid("agente", "k", REASON);
        assertInvalid("a@b", "k", REASON);
        assertInvalid("a <b@c.cl>", "k", REASON);
        assertInvalid("a".repeat(250) + "@x.cl", "k", REASON);
    }

    @Test
    void sinClaveOConClaveDemasiadoLarga_es400() {
        assertInvalid("agente@flashdrop.cl", null, REASON);
        assertInvalid("agente@flashdrop.cl", " ", REASON);
        assertInvalid("agente@flashdrop.cl", "k".repeat(129), REASON);
    }

    @Test
    void motivoFueraDeLosLimitesOConHtml_es400() {
        assertInvalid("agente@flashdrop.cl", "k", null);
        assertInvalid("agente@flashdrop.cl", "k", "corto");
        assertInvalid("agente@flashdrop.cl", "k", "x".repeat(501));
        assertInvalid("agente@flashdrop.cl", "k", "motivo <script>alert(1)</script>");
    }

    @Test
    void claveDeExactamente128Caracteres_esValida_yPedidoInexistente_es404() {
        when(orders.findByIdForUpdate(any())).thenReturn(Optional.empty());
        assertThrows(TicketNotFoundException.class,
                () -> useCase.execute(ORDER, COURIER, "Agente@FlashDrop.cl", "k".repeat(128), REASON));
        verifyNoInteractions(delivery, release);
    }

    @Test
    void elActorSeNormalizaAMinusculas() {
        assertEquals("agente@flashdrop.cl", SupportReleaseOrderUseCase.requireActor("  Agente@FlashDrop.CL "));
    }

    @Test
    void unPedidoSinRepartidorNiOperaciones_noSeInventaUnaLiberacion() {
        Order order = Order.builder().id(ORDER).status(OrderStatus.NUEVO_PEDIDO).build();
        when(orders.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));
        when(operations.findByOrderId(ORDER)).thenReturn(List.of());
        assertThrows(cl.flashdrop.orders.domain.exception.SupportConflictException.class,
                () -> useCase.execute(ORDER, COURIER, "agente@flashdrop.cl", "k", REASON));
        verifyNoInteractions(delivery, release);
    }
}
