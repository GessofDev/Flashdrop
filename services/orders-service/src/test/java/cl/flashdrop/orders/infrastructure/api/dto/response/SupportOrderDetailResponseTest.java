package cl.flashdrop.orders.infrastructure.api.dto.response;

import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.domain.model.ClientInfo;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SupportOrderDetailResponseTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-11T15:00:00Z");

    private static Order.OrderBuilder order(OrderStatus status) {
        return Order.builder().id(IdConverter.toUuid(124L)).status(status).receptionMode(ReceptionMode.SEGURO)
                .paymentMethod(PaymentMethod.TARJETA).createdAt(T0).address("Av. Providencia 1200").commune("Providencia")
                .restaurantId(IdConverter.toUuid(7L)).clientId(IdConverter.toUuid(9L))
                .subtotal(new BigDecimal("10000")).deliveryFee(new BigDecimal("1900")).total(new BigDecimal("11900"))
                .restaurantInfo(RestaurantInfo.builder().restaurantId(IdConverter.toUuid(7L)).name("Burgers House").build())
                .clientInfo(ClientInfo.builder().fullName("Ana Pérez Soto").firstName("Ana").lastName("Pérez Soto")
                        .email("ana@example.com").phone("+56911111111").build());
    }

    private static SupportOrderDetailResponse map(Order order, StatusChange... history) {
        return SupportOrderDetailResponse.from(new SupportOrderDetailUseCase.Detail(
                order, List.of(), List.of(), Arrays.asList(history)));
    }

    private static StatusChange change(OrderStatus previous, OrderStatus status, int minutes, StatusActor actor) {
        return new StatusChange(previous, status, actor, T0.plusMinutes(minutes));
    }

    @Test
    void conservaLosCamposDeSiempre_yRecortaElNombreDelCliente() {
        SupportOrderDetailResponse r = map(order(OrderStatus.PREPARANDO).build());

        assertEquals(124L, r.id());
        assertEquals("Preparando", r.status());
        assertEquals("SEGURO", r.receptionMode());
        assertEquals("Burgers House", r.restaurantName());
        assertEquals("Ana P.", r.clientName());
        assertEquals("Av. Providencia 1200", r.address());
        assertEquals("Providencia", r.commune());
        assertEquals(0, new BigDecimal("11900").compareTo(r.total()));
        assertEquals(List.of(), r.items());
        assertEquals(List.of(), r.deliveryEvents());
        assertEquals(List.of(), r.refunds());
    }

    @Test
    void sinDatosDelClienteElNombreEsNull() {
        assertNull(map(order(OrderStatus.PREPARANDO).clientInfo(null).build()).clientName());
    }

    @Test
    void agregaElMetodoDePagoYElHistorialDelMasAntiguoAlMasNuevo() {
        SupportOrderDetailResponse r = map(order(OrderStatus.PREPARANDO).build(),
                change(null, OrderStatus.PENDIENTE_PAGO, 0, StatusActor.CLIENTE),
                change(OrderStatus.PENDIENTE_PAGO, OrderStatus.NUEVO_PEDIDO, 1, StatusActor.SISTEMA),
                change(OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO, 2, StatusActor.RESTAURANTE));

        assertEquals("Tarjeta", r.paymentMethod());
        assertEquals(3, r.statusHistory().size());
        assertNull(r.statusHistory().get(0).previousStatus());
        assertEquals("Pendiente de pago", r.statusHistory().get(0).status());
        assertEquals("CLIENTE", r.statusHistory().get(0).actorRole());
        assertEquals("Nuevo pedido", r.statusHistory().get(2).previousStatus());
        assertEquals("Preparando", r.statusHistory().get(2).status());
        assertEquals(T0.plusMinutes(2), r.statusHistory().get(2).at());
        assertEquals("RESTAURANTE", r.statusHistory().get(2).actorRole());
        assertNull(r.deliveredAt(), "un pedido sin entregar no tiene hora de entrega");
    }

    @Test
    void unPedidoAnteriorAlHistorialLlegaConLaListaVacia() {
        SupportOrderDetailResponse r = map(order(OrderStatus.ENTREGADO).build());

        assertEquals(List.of(), r.statusHistory());
        assertNull(r.deliveredAt());
    }

    @Test
    void entregaConCodigo_usaLaHoraDelCodigoVerificado() {
        OffsetDateTime verified = T0.plusMinutes(40);
        Order delivered = order(OrderStatus.ENTREGADO).deliveryCodeVerifiedAt(verified).build();

        SupportOrderDetailResponse r = map(delivered,
                change(OrderStatus.RETIRADO, OrderStatus.ENTREGADO, 41, StatusActor.REPARTIDOR));

        assertEquals(verified, r.deliveredAt());
    }

    @Test
    void entregaSinCodigo_usaLaHoraDelCambioAEntregadoDelHistorial() {
        SupportOrderDetailResponse r = map(order(OrderStatus.ENTREGADO).build(),
                change(OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RETIRADO, 30, StatusActor.REPARTIDOR),
                change(OrderStatus.RETIRADO, OrderStatus.ENTREGADO, 45, StatusActor.REPARTIDOR));

        assertEquals(T0.plusMinutes(45), r.deliveredAt());
    }

    @Test
    void elCodigoDeEntregaNuncaSale() {
        assertTrue(Arrays.stream(SupportOrderDetailResponse.class.getRecordComponents())
                .noneMatch(c -> c.getName().toLowerCase().contains("deliverycode")));
        SupportOrderDetailResponse r = map(order(OrderStatus.RETIRADO).deliveryCode("123456").build());
        assertFalse(r.toString().contains("123456"));
    }
}
