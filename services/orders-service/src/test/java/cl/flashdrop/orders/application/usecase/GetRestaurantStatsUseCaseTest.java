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
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.domain.model.RefundReason;
import cl.flashdrop.orders.domain.model.RefundStatus;
import cl.flashdrop.orders.domain.model.RefundType;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.StatusActor;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.model.support.TicketPriority;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.domain.port.RefundRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetRestaurantStatsUseCaseTest {

    @Mock private OrderRepositoryPort orderRepository;
    @Mock private RefundRepositoryPort refundRepository;
    @Mock private OrderStatusHistoryPort statusHistoryPort;
    @Mock private SupportTicketRepositoryPort supportTicketRepository;
    @Mock private CatalogPort catalogPort;

    private GetRestaurantStatsUseCase useCase;

    private static final UUID USER_ID = IdConverter.toUuid(2L);
    private static final UUID RESTAURANT_ID = IdConverter.toUuid(7L);
    private static final UUID ORDER_1 = IdConverter.toUuid(10L);
    private static final UUID ORDER_2 = IdConverter.toUuid(11L);
    private static final UUID ORDER_3 = IdConverter.toUuid(12L);
    private static final OffsetDateTime FROM = OffsetDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime TO = OffsetDateTime.of(2026, 12, 31, 23, 59, 59, 0, ZoneOffset.UTC);
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2027-01-05T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        useCase = new GetRestaurantStatsUseCase(
                orderRepository, refundRepository, statusHistoryPort, supportTicketRepository, catalogPort, FIXED_CLOCK);
    }

    @Test
    void executeOverview_withOrdersAndRefunds_aggregatesByPeriodStatusAndCompletedRefunds() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        // 2026-12-02 02:30 UTC == 2026-12-01 23:30 America/Santiago (UTC-3 in December)
        Order o1 = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .subtotal(new BigDecimal("10000")).deliveryFee(new BigDecimal("2000")).total(new BigDecimal("12000"))
                .createdAt(OffsetDateTime.of(2026, 12, 2, 2, 30, 0, 0, ZoneOffset.UTC))
                .build();
        Order o2 = Order.builder()
                .id(ORDER_2).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .subtotal(new BigDecimal("5000")).deliveryFee(new BigDecimal("1500")).total(new BigDecimal("6500"))
                .createdAt(OffsetDateTime.of(2026, 12, 2, 16, 0, 0, 0, ZoneOffset.UTC))
                .build();
        Order o3 = Order.builder()
                .id(ORDER_3).restaurantId(RESTAURANT_ID).status(OrderStatus.CANCELADO)
                .subtotal(new BigDecimal("8000")).deliveryFee(new BigDecimal("2000")).total(new BigDecimal("10000"))
                .cancelReason("STORE_REJECTED")
                .createdAt(OffsetDateTime.of(2026, 12, 2, 17, 0, 0, 0, ZoneOffset.UTC))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1, o2, o3));

        Refund completed = Refund.builder()
                .id(1L).orderId(ORDER_3).paymentId(100L).type(RefundType.TOTAL)
                .amount(new BigDecimal("10000")).reason(RefundReason.RECHAZO).status(RefundStatus.HECHO)
                .refundKey("k1").createdAt(FROM.plusDays(1)).build();
        Refund pending = Refund.builder()
                .id(2L).orderId(ORDER_2).paymentId(101L).type(RefundType.PARCIAL)
                .amount(new BigDecimal("2000")).reason(RefundReason.F17).status(RefundStatus.PENDIENTE)
                .refundKey("k2").createdAt(FROM.plusDays(2)).build();
        when(refundRepository.findByOrderIds(any())).thenReturn(List.of(completed, pending));

        StatsOverview overview = useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "day", "America/Santiago");

        assertThat(overview.totalOrders()).isEqualTo(3);
        assertThat(overview.totalRevenue()).isEqualByComparingTo("15000");
        assertThat(overview.byPeriod()).hasSize(2);
        assertThat(overview.byPeriod().get(0).period()).isEqualTo("2026-12-01");
        assertThat(overview.byPeriod().get(0).orderCount()).isEqualTo(1);
        assertThat(overview.byPeriod().get(0).revenue()).isEqualByComparingTo("10000");
        assertThat(overview.byPeriod().get(1).period()).isEqualTo("2026-12-02");
        assertThat(overview.byPeriod().get(1).orderCount()).isEqualTo(2);
        assertThat(overview.byPeriod().get(1).revenue()).isEqualByComparingTo("5000");
        assertThat(overview.byStatus()).containsEntry(OrderStatus.ENTREGADO.getValue(), 2L)
                .containsEntry(OrderStatus.CANCELADO.getValue(), 1L);
        assertThat(overview.refunds().totalAmount()).isEqualByComparingTo("10000");
        assertThat(overview.refunds().countByStatus()).containsEntry("HECHO", 1L).containsEntry("PENDIENTE", 1L);
        assertThat(overview.refunds().countByType()).containsEntry("TOTAL", 1L).containsEntry("PARCIAL", 1L);
        assertThat(overview.refunds().countByReason()).containsEntry("RECHAZO", 1L).containsEntry("F17", 1L);
    }

    @Test
    void executeOverview_weekAndMonthGrouping_bucketsProperly() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        Order o1 = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .subtotal(new BigDecimal("1000"))
                // Wednesday 2026-12-02 15:00 UTC -> Monday of that ISO week is 2026-11-30
                .createdAt(OffsetDateTime.of(2026, 12, 2, 15, 0, 0, 0, ZoneOffset.UTC))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1));
        when(refundRepository.findByOrderIds(any())).thenReturn(List.of());

        StatsOverview weekly = useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "week", "UTC");
        StatsOverview monthly = useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "month", "UTC");

        assertThat(weekly.byPeriod().get(0).period()).isEqualTo("2026-11-30");
        assertThat(monthly.byPeriod().get(0).period()).isEqualTo("2026-12");
    }

    @Test
    void executePeakHours_convertsUtcToRequestedTimezone() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        // Tuesday 2026-12-01 16:00 UTC == Tuesday 13:00 America/Santiago (UTC-3)
        Order o1 = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .subtotal(new BigDecimal("12000"))
                .createdAt(OffsetDateTime.of(2026, 12, 1, 16, 15, 0, 0, ZoneOffset.UTC))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1));

        PeakHoursStats result = useCase.executePeakHours(USER_ID, RESTAURANT_ID, FROM, TO, "America/Santiago");

        assertThat(result.cells()).hasSize(1);
        PeakHoursStats.PeakHourCell cell = result.cells().get(0);
        assertThat(cell.weekday()).isEqualTo(2);
        assertThat(cell.hour()).isEqualTo(13);
        assertThat(cell.orderCount()).isEqualTo(1);
        assertThat(cell.revenue()).isEqualByComparingTo("12000");
    }

    @Test
    void executeExportCsv_ordersDataset_escapesQuotesAndNeutralizesFormulas() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        Order o1 = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .subtotal(new BigDecimal("10000")).deliveryFee(new BigDecimal("2000")).total(new BigDecimal("12000"))
                .paymentMethod(PaymentMethod.TARJETA)
                .commune("=SUM(A1), \"Maipu\"")
                .createdAt(OffsetDateTime.of(2026, 12, 2, 16, 0, 0, 0, ZoneOffset.UTC))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1));

        StatsExportResult export = useCase.executeExportCsv(
                USER_ID, RESTAURANT_ID, "orders", FROM, TO, "UTC");

        assertThat(export.filename()).isEqualTo("restaurant-7-orders-2026-12-01_2026-12-31.csv");
        assertThat(export.csvContent()).startsWith("order_id,created_at,status,");
        assertThat(export.csvContent()).contains("\"'=SUM(A1), \"\"Maipu\"\"\"");
    }

    @Test
    void executeExportCsv_productsDataset_aggregatesDeliveredItemsOnly() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        UUID burgerId = IdConverter.toUuid(50L);
        UUID friesId = IdConverter.toUuid(51L);
        Order delivered = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .items(List.of(
                        OrderItem.builder().productId(burgerId).productName("Burger")
                                .quantity(2).unitPrice(new BigDecimal("5000")).lineTotal(new BigDecimal("10000")).build(),
                        OrderItem.builder().productId(friesId).productName("Fries")
                                .quantity(5).unitPrice(new BigDecimal("2000")).lineTotal(new BigDecimal("10000")).build()))
                .createdAt(FROM.plusDays(1)).build();
        Order cancelled = Order.builder()
                .id(ORDER_2).restaurantId(RESTAURANT_ID).status(OrderStatus.CANCELADO)
                .items(List.of(
                        OrderItem.builder().productId(burgerId).productName("Burger")
                                .quantity(10).unitPrice(new BigDecimal("5000")).lineTotal(new BigDecimal("50000")).build()))
                .createdAt(FROM.plusDays(2)).build();
        when(orderRepository.findByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(delivered, cancelled));

        StatsExportResult export = useCase.executeExportCsv(
                USER_ID, RESTAURANT_ID, "products", FROM, TO, "UTC");

        String[] lines = export.csvContent().split("\n");
        assertThat(lines).hasSize(3);
        assertThat(lines[1]).contains(",Fries,5,10000");
        assertThat(lines[2]).contains(",Burger,2,10000");
    }

    @Test
    void executeExportCsv_refundsDataset_outputsRefundRows() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        Order o1 = Order.builder().id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.CANCELADO)
                .createdAt(FROM.plusDays(1)).build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1));
        Refund r1 = Refund.builder()
                .id(9L).orderId(ORDER_1).paymentId(100L).type(RefundType.TOTAL)
                .amount(new BigDecimal("7500")).reason(RefundReason.CANCELACION).status(RefundStatus.HECHO)
                .refundKey("k9").createdAt(FROM.plusDays(1)).build();
        when(refundRepository.findByOrderIds(any())).thenReturn(List.of(r1));

        StatsExportResult export = useCase.executeExportCsv(
                USER_ID, RESTAURANT_ID, "refunds", FROM, TO, "UTC");

        assertThat(export.csvContent()).startsWith("refund_id,order_id,refund_type,amount,reason,status,created_at\n");
        assertThat(export.csvContent()).contains("9,10,TOTAL,7500,CANCELACION,HECHO,");
    }

    @Test
    void executeOperations_computesAcceptanceExpiryStageDurationsAndHistoryCoverage() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        OffsetDateTime created = FROM.plusDays(1);
        Order accepted = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.ENTREGADO)
                .createdAt(created)
                .acceptedAt(created.plusSeconds(120))
                .storeResponseDueAt(created.plusMinutes(5))
                .courierDueAt(created.plusMinutes(20))
                .deliveryId(IdConverter.toUuid(99L))
                .build();
        Order expired = Order.builder()
                .id(ORDER_2).restaurantId(RESTAURANT_ID).status(OrderStatus.CANCELADO)
                .createdAt(created.plusHours(1))
                .storeResponseDueAt(created.plusHours(1).plusMinutes(5))
                .courierDueAt(created.plusHours(1).plusMinutes(20))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(accepted, expired));
        when(statusHistoryPort.findByOrderIds(any())).thenReturn(Map.of(
                ORDER_1, List.of(
                        new StatusChange(null, OrderStatus.NUEVO_PEDIDO, StatusActor.CLIENTE, created),
                        new StatusChange(OrderStatus.NUEVO_PEDIDO, OrderStatus.PREPARANDO, StatusActor.RESTAURANTE, created.plusSeconds(120)),
                        new StatusChange(OrderStatus.PREPARANDO, OrderStatus.LISTO_PARA_RETIRO, StatusActor.RESTAURANTE, created.plusSeconds(600)),
                        new StatusChange(OrderStatus.LISTO_PARA_RETIRO, OrderStatus.RETIRADO, StatusActor.REPARTIDOR, created.plusSeconds(900)))));

        OperationsStats stats = useCase.executeOperations(USER_ID, RESTAURANT_ID, FROM, TO);

        assertThat(stats.totalOrders()).isEqualTo(2);
        assertThat(stats.avgAcceptanceSeconds()).isEqualTo(120.0);
        assertThat(stats.storeResponseExpiredCount()).isEqualTo(1);
        assertThat(stats.storeResponseExpiredRate()).isEqualTo(0.5);
        assertThat(stats.courierTimeoutCount()).isEqualTo(1);
        assertThat(stats.avgCourierWaitSeconds()).isEqualTo(300.0);
        assertThat(stats.ordersWithoutHistoryCount()).isEqualTo(1);
        assertThat(stats.historyCoverageFrom()).isEqualTo(created);
        assertThat(stats.transitionsByActorRole())
                .containsEntry("CLIENTE", 1L)
                .containsEntry("RESTAURANTE", 2L)
                .containsEntry("REPARTIDOR", 1L);
        assertThat(stats.stageDurations()).hasSize(3);
    }

    @Test
    void executeOperations_withFutureTo_doesNotCountInFlightOrderAsExpiredOrTimedOut() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        // Fixed clock is 2027-01-05T12:00:00Z
        OffsetDateTime queryFrom = OffsetDateTime.of(2027, 1, 5, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime futureTo = OffsetDateTime.of(2027, 1, 5, 23, 59, 59, 0, ZoneOffset.UTC);
        OffsetDateTime now = OffsetDateTime.now(FIXED_CLOCK);

        Order inFlight = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).status(OrderStatus.NUEVO_PEDIDO)
                .createdAt(now.minusMinutes(1))
                // Deadline is 5 min in the future, still before futureTo
                .storeResponseDueAt(now.plusMinutes(5))
                .courierDueAt(now.plusMinutes(20))
                .build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, queryFrom, futureTo))
                .thenReturn(List.of(inFlight));
        when(statusHistoryPort.findByOrderIds(any())).thenReturn(Map.of());

        OperationsStats stats = useCase.executeOperations(USER_ID, RESTAURANT_ID, queryFrom, futureTo);

        assertThat(stats.storeResponseExpiredCount()).isZero();
        assertThat(stats.storeResponseExpiredRate()).isZero();
        assertThat(stats.courierTimeoutCount()).isZero();
    }

    @Test
    void executeZonesAndCustomers_groupsCommunesAndClassifiesReturningClients() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        UUID returningClient = IdConverter.toUuid(200L);
        UUID newClient = IdConverter.toUuid(201L);
        Order o1 = Order.builder()
                .id(ORDER_1).restaurantId(RESTAURANT_ID).clientId(returningClient)
                .commune("Maipu").distanceKm(new BigDecimal("2.50")).estimatedMinutes(20)
                .createdAt(FROM.plusDays(1)).build();
        Order o2 = Order.builder()
                .id(ORDER_2).restaurantId(RESTAURANT_ID).clientId(newClient)
                .commune("Maipu").distanceKm(new BigDecimal("3.50")).estimatedMinutes(30)
                .createdAt(FROM.plusDays(2)).build();
        Order o3 = Order.builder()
                .id(ORDER_3).restaurantId(RESTAURANT_ID).clientId(newClient)
                .commune(" ").distanceKm(new BigDecimal("6.00")).estimatedMinutes(40)
                .createdAt(FROM.plusDays(3)).build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1, o2, o3));
        Set<UUID> windowClients = Set.of(returningClient, newClient);
        when(orderRepository.findClientIdsOrderedBefore(RESTAURANT_ID, FROM, windowClients))
                .thenReturn(Set.of(returningClient));

        ZonesAndCustomersStats stats = useCase.executeZonesAndCustomers(USER_ID, RESTAURANT_ID, FROM, TO);

        verify(orderRepository).findClientIdsOrderedBefore(eq(RESTAURANT_ID), eq(FROM), eq(windowClients));
        assertThat(stats.totalOrders()).isEqualTo(3);
        assertThat(stats.avgDistanceKm()).isEqualByComparingTo("4.00");
        assertThat(stats.newCustomers()).isEqualTo(1);
        assertThat(stats.returningCustomers()).isEqualTo(1);
        assertThat(stats.byCommune()).hasSize(2);
        assertThat(stats.byCommune().get(0).commune()).isEqualTo("Maipu");
        assertThat(stats.byCommune().get(0).orderCount()).isEqualTo(2);
        assertThat(stats.byCommune().get(0).avgDistanceKm()).isEqualByComparingTo("3.00");
        assertThat(stats.byCommune().get(0).avgEstimatedMinutes()).isEqualTo(25.0);
        assertThat(stats.byCommune().get(1).commune()).isEqualTo("UNSPECIFIED");
    }

    @Test
    void executeSupportTickets_andTicketsCsv_aggregatesOrderLinkedTickets() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);
        Order o1 = Order.builder().id(ORDER_1).restaurantId(RESTAURANT_ID).createdAt(FROM.plusDays(1)).build();
        when(orderRepository.findHeadersByRestaurantAndCreatedAtBetween(RESTAURANT_ID, FROM, TO))
                .thenReturn(List.of(o1));
        SupportTicket ticket = SupportTicket.builder()
                .id(42L).orderId(ORDER_1).reporterUserId(USER_ID).reporterRole(Role.CLIENTE)
                .category(TicketCategory.PEDIDO_INCORRECTO).priority(TicketPriority.ALTA)
                .status(TicketStatus.RESUELTO)
                .createdAt(FROM.plusDays(1))
                .resolvedAt(FROM.plusDays(1).plusSeconds(600))
                .build();
        when(supportTicketRepository.findByOrderIds(any())).thenReturn(List.of(ticket));

        SupportTicketsStats stats = useCase.executeSupportTickets(USER_ID, RESTAURANT_ID, FROM, TO);
        StatsExportResult export = useCase.executeExportCsv(USER_ID, RESTAURANT_ID, "tickets", FROM, TO, "UTC");

        assertThat(stats.scope()).isEqualTo(SupportTicketsStats.SCOPE_ORDER_LINKED_ONLY);
        assertThat(stats.total()).isEqualTo(1);
        assertThat(stats.byStatus()).containsEntry("RESUELTO", 1L);
        assertThat(stats.byCategory()).containsEntry("PEDIDO_INCORRECTO", 1L);
        assertThat(stats.byPriority()).containsEntry("ALTA", 1L);
        assertThat(stats.avgResolutionSeconds()).isEqualTo(600.0);
        assertThat(export.csvContent()).startsWith("ticket_code,order_id,reporter_role,category,priority,status,");
        assertThat(export.csvContent()).contains("SOP-42,10,CLIENTE,PEDIDO_INCORRECTO,ALTA,RESUELTO,");
    }

    @Test
    void executeOverview_withoutMembership_throwsForbidden() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(false);

        assertThatThrownBy(() -> useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "day", "UTC"))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void executeOverview_windowExceedsMaxDays_throwsDomainException() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);

        assertThatThrownBy(() -> useCase.executeOverview(
                USER_ID, RESTAURANT_ID, FROM, FROM.plusDays(93), "day", "UTC"))
                .isInstanceOf(OrderDomainException.class)
                .hasMessageContaining("92");
    }

    @Test
    void execute_invalidParameters_throwsDomainException() {
        when(catalogPort.checkRestaurantMembership(USER_ID, RESTAURANT_ID)).thenReturn(true);

        assertThatThrownBy(() -> useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "year", "UTC"))
                .isInstanceOf(OrderDomainException.class);
        assertThatThrownBy(() -> useCase.executeOverview(USER_ID, RESTAURANT_ID, FROM, TO, "day", "Mars/Olympus"))
                .isInstanceOf(OrderDomainException.class);
        assertThatThrownBy(() -> useCase.executeExportCsv(USER_ID, RESTAURANT_ID, "unknown", FROM, TO, "UTC"))
                .isInstanceOf(OrderDomainException.class);
    }
}
