package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.ClientEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataClientRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderDeliveryCodeAttemptRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderItemRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Guardar un pedido que ya existe (soltarlo, anularlo tras el retiro) no debe volver a insertar sus lineas ni
 * perder el motivo de rechazo. QA del comercio, D-05 y D-16.
 */
class OrderResaveDbTest extends PostgresIntegrationTestSupport {

    @Autowired
    private SpringDataOrderRepository orderRepository;
    @Autowired
    private SpringDataOrderItemRepository orderItemRepository;
    @Autowired
    private SpringDataOrderDeliveryCodeAttemptRepository deliveryCodeAttemptRepository;
    @Autowired
    private SpringDataClientRepository clientRepository;

    private JpaOrderRepositoryAdapter adapter;
    private UUID clientId;

    @BeforeEach
    void setUp() {
        adapter = new JpaOrderRepositoryAdapter(orderRepository, orderItemRepository, deliveryCodeAttemptRepository);
        ClientEntity client = clientRepository.save(ClientEntity.builder()
                .userId(System.nanoTime())
                .createdAt(OffsetDateTime.now())
                .build());
        clientId = IdConverter.toUuid(client.getId());
    }

    private Order newOrder() {
        return adapter.save(Order.builder()
                .clientId(clientId)
                .restaurantId(IdConverter.toUuid(7L))
                .status(OrderStatus.LISTO_PARA_RETIRO)
                .address("Av. Providencia 1200")
                .subtotal(BigDecimal.valueOf(2500))
                .deliveryFee(BigDecimal.valueOf(2500))
                .total(BigDecimal.valueOf(5000))
                .paymentMethod(PaymentMethod.TARJETA)
                .items(List.of(item(101L, 2, 1000), item(102L, 1, 500)))
                .build());
    }

    private static OrderItem item(long productId, int quantity, long price) {
        return OrderItem.builder()
                .productId(IdConverter.toUuid(productId))
                .productName("Producto " + productId)
                .quantity(quantity)
                .unitPrice(BigDecimal.valueOf(price))
                .lineTotal(BigDecimal.valueOf(price * quantity))
                .build();
    }

    private int storedLines(Order order) {
        return orderItemRepository.findByOrderId(IdConverter.toLong(order.getId())).size();
    }

    @Test
    void guardarOtraVezUnPedidoExistenteNoDuplicaSusLineas() {
        Order created = newOrder();
        assertEquals(2, storedLines(created));

        // Soltar el pedido dos veces: cada vez se lee, se cambia y se guarda.
        for (int i = 0; i < 2; i++) {
            Order loaded = adapter.findById(created.getId()).orElseThrow();
            loaded.setDeliveryId(null);
            Order saved = adapter.save(loaded);
            assertEquals(2, saved.getItems().size());
        }

        // Anular tras el retiro.
        Order loaded = adapter.findById(created.getId()).orElseThrow();
        loaded.setStatus(OrderStatus.CANCELADO);
        adapter.save(loaded);

        assertEquals(2, storedLines(created));
        BigDecimal suma = adapter.findById(created.getId()).orElseThrow().getItems().stream()
                .map(OrderItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, BigDecimal.valueOf(2500).compareTo(suma));
    }

    @Test
    void elMotivoDeRechazoSeGuardaYSobreviveAOtroGuardado() {
        Order created = newOrder();

        adapter.recordRejectionReason(created.getId(), CancellationReason.OTRO, "Se quemo el horno",
                OffsetDateTime.now());

        Order loaded = adapter.findById(created.getId()).orElseThrow();
        assertEquals("OTRO", loaded.getCancelReason());
        assertEquals("Se quemo el horno", loaded.getCancelReasonText());

        adapter.save(loaded);

        Order again = adapter.findById(created.getId()).orElseThrow();
        assertEquals("OTRO", again.getCancelReason());
        assertEquals("Se quemo el horno", again.getCancelReasonText());
    }
}
