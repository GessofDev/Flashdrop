package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RFC-4180 CSV serializer for restaurant statistics exports with formula-injection neutralization.
 */
final class RestaurantStatsCsvExporter {

    private RestaurantStatsCsvExporter() {}

    static String buildOrdersCsv(List<Order> orders, ZoneId zoneId) {
        StringBuilder sb = new StringBuilder();
        sb.append("order_id,created_at,status,subtotal,delivery_fee,total,payment_method,commune,distance_km,accepted_at,cancelled_at,cancel_reason\n");
        for (Order o : orders) {
            appendCsvRow(sb,
                    o.getId() != null ? String.valueOf(IdConverter.toLong(o.getId())) : "",
                    formatTimestamp(o.getCreatedAt(), zoneId),
                    o.getStatus() != null ? o.getStatus().getValue() : "",
                    formatDecimal(o.getSubtotal()),
                    formatDecimal(o.getDeliveryFee()),
                    formatDecimal(o.getTotal()),
                    o.getPaymentMethod() != null ? o.getPaymentMethod().getValue() : "",
                    o.getCommune(),
                    formatDecimal(o.getDistanceKm()),
                    formatTimestamp(o.getAcceptedAt(), zoneId),
                    formatTimestamp(o.getCancelledAt(), zoneId),
                    o.getCancelReason() != null ? o.getCancelReason() : "");
        }
        return sb.toString();
    }

    static String buildProductsCsv(List<Order> orders) {
        Map<UUID, ProductTotals> totals = new LinkedHashMap<>();
        for (Order order : orders) {
            if (order.getStatus() != OrderStatus.ENTREGADO || order.getItems() == null) {
                continue;
            }
            for (OrderItem item : order.getItems()) {
                totals.computeIfAbsent(item.getProductId(), id -> new ProductTotals()).add(item);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("product_id,product_name,quantity_sold,revenue\n");
        totals.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<UUID, ProductTotals> e) -> e.getValue().quantity).reversed()
                        .thenComparing(e -> e.getValue().revenue, Comparator.reverseOrder()))
                .forEach(e -> appendCsvRow(sb,
                        e.getKey() != null ? e.getKey().toString() : "",
                        e.getValue().name,
                        String.valueOf(e.getValue().quantity),
                        formatDecimal(e.getValue().revenue)));
        return sb.toString();
    }

    static String buildRefundsCsv(List<Refund> refunds, ZoneId zoneId) {
        StringBuilder sb = new StringBuilder();
        sb.append("refund_id,order_id,refund_type,amount,reason,status,created_at\n");
        for (Refund r : refunds) {
            appendCsvRow(sb,
                    r.getId() != null ? String.valueOf(r.getId()) : "",
                    r.getOrderId() != null ? String.valueOf(IdConverter.toLong(r.getOrderId())) : "",
                    r.getType() != null ? r.getType().name() : "",
                    formatDecimal(r.getAmount()),
                    r.getReason() != null ? r.getReason().name() : "",
                    r.getStatus() != null ? r.getStatus().name() : "",
                    formatTimestamp(r.getCreatedAt(), zoneId));
        }
        return sb.toString();
    }

    static String buildTicketsCsv(List<SupportTicket> tickets, ZoneId zoneId) {
        StringBuilder sb = new StringBuilder();
        sb.append("ticket_code,order_id,reporter_role,category,priority,status,created_at,resolved_at,closed_at\n");
        for (SupportTicket t : tickets) {
            appendCsvRow(sb,
                    t.code(),
                    t.getOrderId() != null ? String.valueOf(IdConverter.toLong(t.getOrderId())) : "",
                    t.getReporterRole() != null ? t.getReporterRole().name() : "",
                    t.getCategory() != null ? t.getCategory().name() : "",
                    t.getPriority() != null ? t.getPriority().name() : "",
                    t.getStatus() != null ? t.getStatus().name() : "",
                    formatTimestamp(t.getCreatedAt(), zoneId),
                    formatTimestamp(t.getResolvedAt(), zoneId),
                    formatTimestamp(t.getClosedAt(), zoneId));
        }
        return sb.toString();
    }

    private static void appendCsvRow(StringBuilder sb, String... fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsv(fields[i]));
        }
        sb.append('\n');
    }

    static String escapeCsv(String raw) {
        if (raw == null) {
            return "";
        }
        String safe = raw;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                safe = "'" + safe;
            }
        }
        if (safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\n') >= 0 || safe.indexOf('\r') >= 0) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private static String formatTimestamp(OffsetDateTime value, ZoneId zoneId) {
        return value == null ? "" : value.atZoneSameInstant(zoneId).toOffsetDateTime().toString();
    }

    private static String formatDecimal(BigDecimal value) {
        return value == null ? "" : value.toPlainString();
    }

    private static final class ProductTotals {
        private String name;
        private long quantity;
        private BigDecimal revenue = BigDecimal.ZERO;

        void add(OrderItem item) {
            if (name == null) {
                name = item.getProductName();
            }
            quantity += item.getQuantity();
            if (item.getLineTotal() != null) {
                revenue = revenue.add(item.getLineTotal());
            }
        }
    }
}
