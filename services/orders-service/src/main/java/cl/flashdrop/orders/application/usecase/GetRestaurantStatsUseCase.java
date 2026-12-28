package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.application.dto.OperationsStats;
import cl.flashdrop.orders.application.dto.PeakHoursStats;
import cl.flashdrop.orders.application.dto.StatsExportResult;
import cl.flashdrop.orders.application.dto.StatsOverview;
import cl.flashdrop.orders.application.dto.SupportTicketsStats;
import cl.flashdrop.orders.application.dto.ZonesAndCustomersStats;
import cl.flashdrop.orders.domain.exception.ForbiddenOperationException;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.RefundStatus;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Restaurant statistics use cases (overview, peak hours, and CSV exports) built solely on
 * existing orders-service tables without schema changes.
 */
@Service
@RequiredArgsConstructor
public class GetRestaurantStatsUseCase {

    public static final int MAX_WINDOW_DAYS = 92;
    public static final String DEFAULT_TIMEZONE = "America/Santiago";

    private static final Set<String> VALID_GROUP_BY = Set.of("day", "week", "month");
    private static final Set<String> VALID_DATASETS = Set.of("orders", "products", "refunds", "tickets");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final OrderRepositoryPort orderRepository;
    private final RefundRepositoryPort refundRepository;
    private final OrderStatusHistoryPort statusHistoryPort;
    private final SupportTicketRepositoryPort supportTicketRepository;
    private final CatalogPort catalogPort;

    @Transactional(readOnly = true)
    public StatsOverview executeOverview(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to,
            String rawGroupBy, String rawTimezone) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);
        String groupBy = parseGroupBy(rawGroupBy);
        ZoneId zoneId = parseZoneId(rawTimezone);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        Map<String, PeriodAccumulator> byPeriod = new TreeMap<>();
        Map<String, Long> byStatus = new TreeMap<>();
        BigDecimal totalRevenue = BigDecimal.ZERO;

        for (Order order : orders) {
            OrderStatus status = order.getStatus();
            String statusKey = status != null ? status.getValue() : "UNKNOWN";
            byStatus.merge(statusKey, 1L, Long::sum);

            boolean delivered = status == OrderStatus.ENTREGADO;
            BigDecimal orderRevenue = delivered && order.getSubtotal() != null ? order.getSubtotal() : BigDecimal.ZERO;
            totalRevenue = totalRevenue.add(orderRevenue);

            String periodKey = formatPeriod(order.getCreatedAt(), groupBy, zoneId);
            byPeriod.computeIfAbsent(periodKey, k -> new PeriodAccumulator()).add(orderRevenue);
        }

        List<StatsOverview.PeriodPoint> periodPoints = byPeriod.entrySet().stream()
                .map(e -> new StatsOverview.PeriodPoint(e.getKey(), e.getValue().count, e.getValue().revenue))
                .toList();

        List<UUID> orderIds = orders.stream().map(Order::getId).toList();
        List<Refund> refunds = orderIds.isEmpty() ? List.of() : refundRepository.findByOrderIds(orderIds);

        return new StatsOverview(
                restaurantId,
                from,
                to,
                groupBy,
                zoneId.getId(),
                orders.size(),
                totalRevenue,
                periodPoints,
                byStatus,
                buildRefundStats(refunds));
    }

    @Transactional(readOnly = true)
    public PeakHoursStats executePeakHours(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to, String rawTimezone) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);
        ZoneId zoneId = parseZoneId(rawTimezone);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        Map<WeekdayHourKey, PeriodAccumulator> cells = new TreeMap<>(
                Comparator.comparingInt(WeekdayHourKey::weekday).thenComparingInt(WeekdayHourKey::hour));

        for (Order order : orders) {
            if (order.getCreatedAt() == null) {
                continue;
            }
            ZonedDateTime local = order.getCreatedAt().atZoneSameInstant(zoneId);
            WeekdayHourKey key = new WeekdayHourKey(local.getDayOfWeek().getValue(), local.getHour());
            BigDecimal revenue = order.getStatus() == OrderStatus.ENTREGADO && order.getSubtotal() != null
                    ? order.getSubtotal()
                    : BigDecimal.ZERO;
            cells.computeIfAbsent(key, k -> new PeriodAccumulator()).add(revenue);
        }

        List<PeakHoursStats.PeakHourCell> cellList = cells.entrySet().stream()
                .map(e -> new PeakHoursStats.PeakHourCell(
                        e.getKey().weekday(), e.getKey().hour(), e.getValue().count, e.getValue().revenue))
                .toList();

        return new PeakHoursStats(restaurantId, from, to, zoneId.getId(), cellList);
    }

    @Transactional(readOnly = true)
    public OperationsStats executeOperations(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        List<UUID> orderIds = orders.stream().map(Order::getId).toList();
        Map<UUID, List<StatusChange>> historyByOrder = orderIds.isEmpty()
                ? Map.of()
                : statusHistoryPort.findByOrderIds(orderIds);

        long acceptSamples = 0;
        double acceptTotalSeconds = 0;
        long storeDueCount = 0;
        long storeExpiredCount = 0;
        long courierTimeoutCount = 0;
        long courierWaitSamples = 0;
        double courierWaitTotalSeconds = 0;
        long ordersWithoutHistory = 0;
        OffsetDateTime historyCoverageFrom = null;

        Map<StageKey, DurationAccumulator> stageAccumulators = new TreeMap<>(
                Comparator.comparing(StageKey::fromStatus).thenComparing(StageKey::toStatus));
        Map<String, Long> transitionsByActor = new TreeMap<>();

        for (Order order : orders) {
            if (order.getAcceptedAt() != null && order.getCreatedAt() != null) {
                long secs = Duration.between(order.getCreatedAt(), order.getAcceptedAt()).toSeconds();
                if (secs >= 0) {
                    acceptTotalSeconds += secs;
                    acceptSamples++;
                }
            }
            if (order.getStoreResponseDueAt() != null) {
                storeDueCount++;
                boolean closedWithoutAccept = order.getStatus() == OrderStatus.CANCELADO
                        || order.getStatus() == OrderStatus.RECHAZADO;
                if (order.getAcceptedAt() == null
                        && (closedWithoutAccept || order.getStoreResponseDueAt().isBefore(to))) {
                    storeExpiredCount++;
                }
            }
            if (order.getCourierDueAt() != null && order.getDeliveryId() == null) {
                boolean closedUnassigned = order.getStatus() == OrderStatus.CANCELADO
                        || order.getStatus() == OrderStatus.RECHAZADO;
                if (closedUnassigned || order.getCourierDueAt().isBefore(to)) {
                    courierTimeoutCount++;
                }
            }

            List<StatusChange> timeline = historyByOrder.getOrDefault(order.getId(), List.of());
            if (timeline.isEmpty()) {
                ordersWithoutHistory++;
                continue;
            }

            OffsetDateTime readyAt = null;
            OffsetDateTime pickedUpAt = null;
            for (int i = 0; i < timeline.size(); i++) {
                StatusChange change = timeline.get(i);
                if (change.at() != null && (historyCoverageFrom == null || change.at().isBefore(historyCoverageFrom))) {
                    historyCoverageFrom = change.at();
                }
                if (change.actor() != null) {
                    transitionsByActor.merge(change.actor().name(), 1L, Long::sum);
                }
                if (change.status() == OrderStatus.LISTO_PARA_RETIRO && readyAt == null) {
                    readyAt = change.at();
                }
                if (readyAt != null && pickedUpAt == null
                        && (change.status() == OrderStatus.RETIRADO
                        || change.status() == OrderStatus.EN_CAMINO
                        || change.status() == OrderStatus.ENTREGADO)) {
                    pickedUpAt = change.at();
                }
                if (i > 0) {
                    StatusChange prev = timeline.get(i - 1);
                    if (prev.status() != null && change.status() != null
                            && prev.at() != null && change.at() != null) {
                        long secs = Duration.between(prev.at(), change.at()).toSeconds();
                        if (secs >= 0) {
                            StageKey key = new StageKey(prev.status().getValue(), change.status().getValue());
                            stageAccumulators.computeIfAbsent(key, k -> new DurationAccumulator()).add(secs);
                        }
                    }
                }
            }
            if (readyAt != null && pickedUpAt != null) {
                long secs = Duration.between(readyAt, pickedUpAt).toSeconds();
                if (secs >= 0) {
                    courierWaitTotalSeconds += secs;
                    courierWaitSamples++;
                }
            }
        }

        Double avgAcceptance = acceptSamples > 0 ? roundTwoDecimals(acceptTotalSeconds / acceptSamples) : null;
        double storeExpiredRate = storeDueCount > 0 ? roundFourDecimals((double) storeExpiredCount / storeDueCount) : 0.0;
        Double avgCourierWait = courierWaitSamples > 0
                ? roundTwoDecimals(courierWaitTotalSeconds / courierWaitSamples)
                : null;

        List<OperationsStats.StageDuration> stages = stageAccumulators.entrySet().stream()
                .map(e -> new OperationsStats.StageDuration(
                        e.getKey().fromStatus(),
                        e.getKey().toStatus(),
                        roundTwoDecimals(e.getValue().average()),
                        e.getValue().count))
                .toList();

        return new OperationsStats(
                restaurantId,
                from,
                to,
                orders.size(),
                avgAcceptance,
                storeExpiredCount,
                storeExpiredRate,
                avgCourierWait,
                courierTimeoutCount,
                ordersWithoutHistory,
                historyCoverageFrom,
                stages,
                transitionsByActor);
    }

    @Transactional(readOnly = true)
    public ZonesAndCustomersStats executeZonesAndCustomers(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        Set<UUID> priorClients = orders.isEmpty()
                ? Set.of()
                : orderRepository.findClientIdsOrderedBefore(restaurantId, from);

        Set<UUID> uniqueClients = new HashSet<>();
        BigDecimal totalDistance = BigDecimal.ZERO;
        long distanceSamples = 0;
        Map<String, CommuneAccumulator> byCommune = new TreeMap<>();

        for (Order order : orders) {
            if (order.getClientId() != null) {
                uniqueClients.add(order.getClientId());
            }
            if (order.getDistanceKm() != null) {
                totalDistance = totalDistance.add(order.getDistanceKm());
                distanceSamples++;
            }
            String commune = (order.getCommune() == null || order.getCommune().isBlank())
                    ? "UNSPECIFIED"
                    : order.getCommune().trim();
            byCommune.computeIfAbsent(commune, k -> new CommuneAccumulator())
                    .add(order.getDistanceKm(), order.getEstimatedMinutes());
        }

        long returningCustomers = 0;
        long newCustomers = 0;
        for (UUID clientId : uniqueClients) {
            if (priorClients.contains(clientId)) {
                returningCustomers++;
            } else {
                newCustomers++;
            }
        }

        BigDecimal avgDistanceKm = distanceSamples > 0
                ? totalDistance.divide(BigDecimal.valueOf(distanceSamples), 2, RoundingMode.HALF_UP)
                : null;

        List<ZonesAndCustomersStats.CommuneStats> communeStats = byCommune.entrySet().stream()
                .map(e -> e.getValue().toStats(e.getKey()))
                .sorted(Comparator.comparingLong(ZonesAndCustomersStats.CommuneStats::orderCount).reversed()
                        .thenComparing(ZonesAndCustomersStats.CommuneStats::commune))
                .toList();

        return new ZonesAndCustomersStats(
                restaurantId,
                from,
                to,
                orders.size(),
                avgDistanceKm,
                newCustomers,
                returningCustomers,
                communeStats);
    }

    @Transactional(readOnly = true)
    public SupportTicketsStats executeSupportTickets(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        List<UUID> orderIds = orders.stream().map(Order::getId).toList();
        List<SupportTicket> tickets = orderIds.isEmpty()
                ? List.of()
                : supportTicketRepository.findByOrderIds(orderIds);

        Map<String, Long> byStatus = new TreeMap<>();
        Map<String, Long> byCategory = new TreeMap<>();
        Map<String, Long> byPriority = new TreeMap<>();
        long resolvedSamples = 0;
        double resolvedTotalSeconds = 0;

        for (SupportTicket ticket : tickets) {
            if (ticket.getStatus() != null) {
                byStatus.merge(ticket.getStatus().name(), 1L, Long::sum);
            }
            if (ticket.getCategory() != null) {
                byCategory.merge(ticket.getCategory().name(), 1L, Long::sum);
            }
            if (ticket.getPriority() != null) {
                byPriority.merge(ticket.getPriority().name(), 1L, Long::sum);
            }
            if (ticket.getCreatedAt() != null && ticket.getResolvedAt() != null) {
                long secs = Duration.between(ticket.getCreatedAt(), ticket.getResolvedAt()).toSeconds();
                if (secs >= 0) {
                    resolvedTotalSeconds += secs;
                    resolvedSamples++;
                }
            }
        }

        Double avgResolutionSeconds = resolvedSamples > 0
                ? roundTwoDecimals(resolvedTotalSeconds / resolvedSamples)
                : null;

        return new SupportTicketsStats(
                restaurantId,
                from,
                to,
                SupportTicketsStats.SCOPE_ORDER_LINKED_ONLY,
                tickets.size(),
                byStatus,
                byCategory,
                byPriority,
                avgResolutionSeconds);
    }

    @Transactional(readOnly = true)
    public StatsExportResult executeExportCsv(
            UUID currentUserId, UUID restaurantId, String rawDataset,
            OffsetDateTime from, OffsetDateTime to, String rawTimezone) {
        validateAccessAndWindow(currentUserId, restaurantId, from, to);
        String dataset = parseDataset(rawDataset);
        ZoneId zoneId = parseZoneId(rawTimezone);

        List<Order> orders = orderRepository.findByRestaurantAndCreatedAtBetween(restaurantId, from, to);
        String csv = switch (dataset) {
            case "orders" -> buildOrdersCsv(orders, zoneId);
            case "products" -> buildProductsCsv(orders);
            case "refunds" -> buildRefundsCsv(orders, zoneId);
            case "tickets" -> buildTicketsCsv(orders, zoneId);
            default -> throw new OrderDomainException(
                    "Invalid dataset: " + rawDataset + ". Valid values: orders, products, refunds, tickets");
        };

        long longId = IdConverter.toLong(restaurantId);
        String fromDate = from.atZoneSameInstant(zoneId).toLocalDate().format(DAY_FMT);
        String toDate = to.atZoneSameInstant(zoneId).toLocalDate().format(DAY_FMT);
        String filename = "restaurant-" + longId + "-" + dataset + "-" + fromDate + "_" + toDate + ".csv";
        return new StatsExportResult(filename, csv);
    }

    private void validateAccessAndWindow(
            UUID currentUserId, UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        if (!catalogPort.checkRestaurantMembership(currentUserId, restaurantId)) {
            throw new ForbiddenOperationException("No puedes consultar las ventas de otro restaurante");
        }
        if (from == null || to == null) {
            throw new OrderDomainException("Both 'from' and 'to' parameters are required");
        }
        if (!from.isBefore(to)) {
            throw new OrderDomainException("'from' must be strictly before 'to'");
        }
        if (Duration.between(from, to).compareTo(Duration.ofDays(MAX_WINDOW_DAYS)) > 0) {
            throw new OrderDomainException("Date range cannot exceed " + MAX_WINDOW_DAYS + " days");
        }
    }

    private static String parseGroupBy(String rawGroupBy) {
        String normalized = rawGroupBy == null || rawGroupBy.isBlank()
                ? "day"
                : rawGroupBy.trim().toLowerCase(Locale.ROOT);
        if (!VALID_GROUP_BY.contains(normalized)) {
            throw new OrderDomainException("Invalid groupBy: " + rawGroupBy + ". Valid values: day, week, month");
        }
        return normalized;
    }

    private static String parseDataset(String rawDataset) {
        String normalized = rawDataset == null ? "" : rawDataset.trim().toLowerCase(Locale.ROOT);
        if (!VALID_DATASETS.contains(normalized)) {
            throw new OrderDomainException(
                    "Invalid dataset: " + rawDataset + ". Valid values: orders, products, refunds, tickets");
        }
        return normalized;
    }

    private static ZoneId parseZoneId(String rawTimezone) {
        if (rawTimezone == null || rawTimezone.isBlank()) {
            return ZoneId.of(DEFAULT_TIMEZONE);
        }
        try {
            return ZoneId.of(rawTimezone.trim());
        } catch (Exception e) {
            throw new OrderDomainException("Invalid timezone: " + rawTimezone);
        }
    }

    private static String formatPeriod(OffsetDateTime timestamp, String groupBy, ZoneId zoneId) {
        if (timestamp == null) {
            return "unknown";
        }
        var date = timestamp.atZoneSameInstant(zoneId).toLocalDate();
        return switch (groupBy) {
            case "week" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).format(DAY_FMT);
            case "month" -> date.format(MONTH_FMT);
            default -> date.format(DAY_FMT);
        };
    }

    private static StatsOverview.RefundStats buildRefundStats(List<Refund> refunds) {
        BigDecimal totalCompleted = BigDecimal.ZERO;
        Map<String, Long> byStatus = new TreeMap<>();
        Map<String, Long> byType = new TreeMap<>();
        Map<String, Long> byReason = new TreeMap<>();

        for (Refund refund : refunds) {
            if (refund.getStatus() == RefundStatus.HECHO && refund.getAmount() != null) {
                totalCompleted = totalCompleted.add(refund.getAmount());
            }
            if (refund.getStatus() != null) {
                byStatus.merge(refund.getStatus().name(), 1L, Long::sum);
            }
            if (refund.getType() != null) {
                byType.merge(refund.getType().name(), 1L, Long::sum);
            }
            if (refund.getReason() != null) {
                byReason.merge(refund.getReason().name(), 1L, Long::sum);
            }
        }
        return new StatsOverview.RefundStats(totalCompleted, byStatus, byType, byReason);
    }

    private String buildOrdersCsv(List<Order> orders, ZoneId zoneId) {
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

    private String buildProductsCsv(List<Order> orders) {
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

    private String buildRefundsCsv(List<Order> orders, ZoneId zoneId) {
        List<UUID> orderIds = orders.stream().map(Order::getId).toList();
        List<Refund> refunds = orderIds.isEmpty() ? List.of() : refundRepository.findByOrderIds(orderIds);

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

    private String buildTicketsCsv(List<Order> orders, ZoneId zoneId) {
        List<UUID> orderIds = orders.stream().map(Order::getId).toList();
        List<SupportTicket> tickets = orderIds.isEmpty()
                ? List.of()
                : supportTicketRepository.findByOrderIds(orderIds);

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

    private static double roundTwoDecimals(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static double roundFourDecimals(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).doubleValue();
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

    private record WeekdayHourKey(int weekday, int hour) {}

    private record StageKey(String fromStatus, String toStatus) {}

    private static final class DurationAccumulator {
        private long count;
        private double totalSeconds;

        void add(long seconds) {
            count++;
            totalSeconds += seconds;
        }

        double average() {
            return count == 0 ? 0.0 : totalSeconds / count;
        }
    }

    private static final class CommuneAccumulator {
        private long orderCount;
        private BigDecimal distanceTotal = BigDecimal.ZERO;
        private long distanceSamples;
        private double estimatedMinutesTotal;
        private long estimatedMinutesSamples;

        void add(BigDecimal distanceKm, Integer estimatedMinutes) {
            orderCount++;
            if (distanceKm != null) {
                distanceTotal = distanceTotal.add(distanceKm);
                distanceSamples++;
            }
            if (estimatedMinutes != null) {
                estimatedMinutesTotal += estimatedMinutes;
                estimatedMinutesSamples++;
            }
        }

        ZonesAndCustomersStats.CommuneStats toStats(String commune) {
            BigDecimal avgDist = distanceSamples > 0
                    ? distanceTotal.divide(BigDecimal.valueOf(distanceSamples), 2, RoundingMode.HALF_UP)
                    : null;
            Double avgMinutes = estimatedMinutesSamples > 0
                    ? roundTwoDecimals(estimatedMinutesTotal / estimatedMinutesSamples)
                    : null;
            return new ZonesAndCustomersStats.CommuneStats(commune, orderCount, avgDist, avgMinutes);
        }
    }

    private static final class PeriodAccumulator {
        private long count;
        private BigDecimal revenue = BigDecimal.ZERO;

        void add(BigDecimal amount) {
            count++;
            revenue = revenue.add(amount);
        }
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
