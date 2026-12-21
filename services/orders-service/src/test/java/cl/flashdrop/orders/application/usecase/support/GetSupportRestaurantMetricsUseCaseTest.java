package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.port.SupportMetricsPort;
import cl.flashdrop.orders.domain.port.SupportMetricsPort.Count;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GetSupportRestaurantMetricsUseCaseTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-21T12:00:00Z");

    private final SupportMetricsPort port = mock(SupportMetricsPort.class);
    private final GetSupportRestaurantMetricsUseCase useCase = new GetSupportRestaurantMetricsUseCase(port,
            Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC));

    private void counts(Count... rows) {
        when(port.countPaidOrders(any(), any(), any())).thenReturn(List.of(rows));
    }

    @Test
    void sinFechas_usaLosUltimos30Dias_yConsultaElComercioIndicado() {
        counts();

        var m = useCase.execute(9, null, null);

        assertEquals(NOW, m.to());
        assertEquals(NOW.minusDays(30), m.from());
        verify(port).countPaidOrders(IdConverter.toUuid(9), NOW.minusDays(30), NOW);
    }

    @Test
    void conSoloFrom_oSoloTo_completaElOtroExtremo() {
        counts();
        assertEquals(NOW, useCase.execute(9, NOW.minusDays(3), null).to());
        assertEquals(NOW.minusDays(40).minusDays(0), useCase.execute(9, null, NOW.minusDays(10)).from());
    }

    @Test
    void comercioSinPedidos_devuelveCeros_noError() {
        counts();

        var m = useCase.execute(9, null, null);

        assertEquals(0, m.totalOrders());
        assertEquals(0, m.rejectedOrders());
        assertEquals(0, m.cancelledOrders());
        assertEquals(0, BigDecimal.ZERO.compareTo(m.rejectionRate()));
        assertTrue(m.rejectionReasons().isEmpty());
        assertTrue(m.cancelReasons().isEmpty());
    }

    @Test
    void tasaDeRechazo_esRechazadosSobreTotal_yLosCanceladosNoLaSuben() {
        counts(new Count(OrderStatus.ENTREGADO, null, 100),
                new Count(OrderStatus.RECHAZADO, "SIN_STOCK", 11),
                new Count(OrderStatus.RECHAZADO, null, 7),
                new Count(OrderStatus.CANCELADO, "NO_STORE_RESPONSE", 4),
                new Count(OrderStatus.CANCELADO, "", 2));

        var m = useCase.execute(9, null, null);

        assertEquals(124, m.totalOrders());
        assertEquals(18, m.rejectedOrders());
        assertEquals(6, m.cancelledOrders());
        assertEquals(new BigDecimal("0.1452"), m.rejectionRate());
        assertEquals(List.of(new GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_STOCK", 11),
                new GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_MOTIVO", 7)), m.rejectionReasons());
        assertEquals(List.of(new GetSupportRestaurantMetricsUseCase.ReasonCount("NO_STORE_RESPONSE", 4),
                new GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_MOTIVO", 2)), m.cancelReasons());
    }

    @Test
    void motivoNuloVacioOEnBlanco_seUnenEnSinMotivo() {
        counts(new Count(OrderStatus.RECHAZADO, null, 1), new Count(OrderStatus.RECHAZADO, "", 2),
                new Count(OrderStatus.RECHAZADO, "   ", 3));

        var m = useCase.execute(9, null, null);

        assertEquals(List.of(new GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_MOTIVO", 6)), m.rejectionReasons());
    }

    @Test
    void aIgualCantidad_losMotivosSeOrdenanPorNombre() {
        counts(new Count(OrderStatus.RECHAZADO, "OTRO", 2), new Count(OrderStatus.RECHAZADO, "ALTA_DEMANDA", 2),
                new Count(OrderStatus.RECHAZADO, "SIN_STOCK", 5));

        var m = useCase.execute(9, null, null);

        assertEquals(List.of("SIN_STOCK", "ALTA_DEMANDA", "OTRO"),
                m.rejectionReasons().stream().map(GetSupportRestaurantMetricsUseCase.ReasonCount::reason).toList());
    }

    @Test
    void unPedidoRechazadoDeUnTotalDeTres_seRedondeaACuatroDecimales() {
        counts(new Count(OrderStatus.RECHAZADO, null, 1), new Count(OrderStatus.ENTREGADO, null, 2));
        assertEquals(new BigDecimal("0.3333"), useCase.execute(9, null, null).rejectionRate());
    }

    @Test
    void validaIdYRango() {
        assertThrows(TicketValidationException.class, () -> useCase.execute(0, null, null));
        assertThrows(TicketValidationException.class, () -> useCase.execute(-5, null, null));
        assertThrows(TicketValidationException.class, () -> useCase.execute(9, NOW, NOW.minusSeconds(1)));
        assertDoesNotThrow(() -> useCase.execute(9, NOW, NOW));
    }
}
