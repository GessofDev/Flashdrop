package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.port.SupportMetricsPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Metricas de un comercio para el agente de soporte, sobre los pedidos pagados del periodo. Un cancelado sin
 * motivo (el cliente cancela un pedido ya pagado) y un rechazo sin motivo salen como {@code SIN_MOTIVO}. Los
 * pedidos que la tienda no respondio quedan "Cancelado" (NO_STORE_RESPONSE): se informan aparte en
 * {@code cancelReasons} y no suben la tasa de rechazo.
 */
@Service
@RequiredArgsConstructor
public class GetSupportRestaurantMetricsUseCase {

    public static final String NO_REASON = "SIN_MOTIVO";
    static final int DEFAULT_DAYS = 30;

    public record ReasonCount(String reason, long count) {
    }

    public record Metrics(long restaurantId, OffsetDateTime from, OffsetDateTime to, long totalOrders,
                          long rejectedOrders, long cancelledOrders, BigDecimal rejectionRate,
                          List<ReasonCount> rejectionReasons, List<ReasonCount> cancelReasons) {
    }

    private final SupportMetricsPort metrics;
    private final Clock clock;

    public Metrics execute(long restaurantId, OffsetDateTime from, OffsetDateTime to) {
        if (restaurantId <= 0) {
            throw new TicketValidationException("restaurantId debe ser positivo");
        }
        OffsetDateTime end = to != null ? to : OffsetDateTime.now(clock);
        OffsetDateTime start = from != null ? from : end.minusDays(DEFAULT_DAYS);
        if (start.isAfter(end)) {
            throw new TicketValidationException("from no puede ser posterior a to");
        }

        long total = 0;
        long rejected = 0;
        long cancelled = 0;
        Map<String, Long> rejectionReasons = new TreeMap<>();
        Map<String, Long> cancelReasons = new TreeMap<>();
        for (var row : metrics.countPaidOrders(IdConverter.toUuid(restaurantId), start, end)) {
            total += row.count();
            String reason = row.reason() == null || row.reason().isBlank() ? NO_REASON : row.reason().strip();
            if (row.status() == OrderStatus.RECHAZADO) {
                rejected += row.count();
                rejectionReasons.merge(reason, row.count(), Long::sum);
            } else if (row.status() == OrderStatus.CANCELADO) {
                cancelled += row.count();
                cancelReasons.merge(reason, row.count(), Long::sum);
            }
        }
        BigDecimal rate = total == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(rejected).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
        return new Metrics(restaurantId, start, end, total, rejected, cancelled, rate, ranked(rejectionReasons),
                ranked(cancelReasons));
    }

    /** Del motivo mas frecuente al menos frecuente; a igual cantidad, por nombre. */
    private static List<ReasonCount> ranked(Map<String, Long> counts) {
        return counts.entrySet().stream().map(e -> new ReasonCount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(ReasonCount::count).reversed().thenComparing(ReasonCount::reason))
                .toList();
    }
}
