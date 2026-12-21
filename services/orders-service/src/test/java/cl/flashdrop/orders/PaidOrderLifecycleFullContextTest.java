package cl.flashdrop.orders;

import cl.flashdrop.orders.domain.port.OrderStatusHistoryPort;
import cl.flashdrop.orders.application.command.CreateOrderCommand;
import cl.flashdrop.orders.application.dto.CreatedOrderResult;
import cl.flashdrop.orders.application.service.UnattendedOrderTimeoutJobs;
import cl.flashdrop.orders.application.usecase.ConfirmPaymentUseCase;
import cl.flashdrop.orders.application.usecase.CreateOrderUseCase;
import cl.flashdrop.orders.application.usecase.QuoteOrderUseCase;
import cl.flashdrop.orders.application.usecase.RetryPaymentUseCase;
import cl.flashdrop.orders.application.usecase.UpdateOrderStatusUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.domain.exception.SupportConflictException;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.DeliveryOperationState;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.DeliveryOperationRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportOrderSearchPort;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import org.springframework.http.HttpStatus;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.DeliveryRoute;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.Payment;
import cl.flashdrop.orders.domain.model.PaymentStatus;
import cl.flashdrop.orders.domain.model.ProductInfo;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.DeliveryPort;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.PaymentRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.AdminDeliveryTariffController;
import cl.flashdrop.orders.infrastructure.api.AdminOrderPolicyController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Validacion de punta a punta del flujo de esta entrega (F7 + F8): la aplicacion COMPLETA (contexto de Spring,
 * tareas programadas habilitadas, las 14 migraciones de Flyway) contra PostgreSQL real. Solo se simulan los
 * servicios vecinos (Catalog, Delivery y el broker de eventos); la base de datos, los casos de uso, la tarifa,
 * la pasarela simulada y las tareas son los reales.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "orders.delivery-code.secret=lifecycle-test-secret",
        "orders.payment.webhook-secret=lifecycle-webhook",
        "internal.api.key=test-internal-key",
        // La tarea programada no debe correr sola durante la prueba: los plazos se simulan a mano.
        "flashdrop.orders.timeouts.courier-wait-delay-ms=3600000",
        "flashdrop.orders.recovery.pending-operations-delay-ms=3600000"
})
class PaidOrderLifecycleFullContextTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:15-alpine"))
                    .withDatabaseName("orders_lifecycle").withUsername("orders_app").withPassword("orders_app_pass");

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockBean private CatalogPort catalogPort;
    @MockBean private DeliveryPort deliveryPort;
    @MockBean private EventPublisherPort eventPublisher;

    @Autowired private CreateOrderUseCase createOrder;
    @Autowired private QuoteOrderUseCase quoteOrder;
    @Autowired private ConfirmPaymentUseCase confirmPayment;
    @Autowired private RetryPaymentUseCase retryPayment;
    @Autowired private UpdateOrderStatusUseCase updateStatus;
    @Autowired private UnattendedOrderTimeoutJobs timeoutJobs;
    @Autowired private OrderRepositoryPort orders;
    @Autowired private OrderStatusHistoryPort history;
    @Autowired private SupportReleaseOrderUseCase supportRelease;
    @Autowired private DeliveryOperationRepositoryPort deliveryOperations;
    @Autowired private SupportOrderSearchPort supportSearch;
    @Autowired private ClientPort clientPort;
    @Autowired private cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase supportMetrics;
    @Autowired private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired private PaymentRepositoryPort payments;
    @Autowired private AdminDeliveryTariffController adminTariff;
    @Autowired private AdminOrderPolicyController adminPolicy;

    private static final AtomicLong IDS = new AtomicLong(1000);
    private static final UUID RESTAURANT = IdConverter.toUuid(7L);
    private static final UUID RESTAURANT_OWNER = IdConverter.toUuid(77L);

    private UUID productId;
    private UUID clientUser;

    @BeforeEach
    void setUp() {
        long n = IDS.incrementAndGet();
        productId = IdConverter.toUuid(n);
        clientUser = IdConverter.toUuid(n + 5000);
        when(catalogPort.findProductsByIds(List.of(productId))).thenReturn(List.of(ProductInfo.builder()
                .id(productId).restaurantId(RESTAURANT).name("Pizza").price(new BigDecimal("5000"))
                .available(true).dimension(3).build()));
        when(catalogPort.findRestaurantById(RESTAURANT)).thenReturn(Optional.of(RestaurantInfo.builder()
                .restaurantId(RESTAURANT).name("Local").address("Calle 1")
                .latitude(new BigDecimal("-33.4500")).longitude(new BigDecimal("-70.6600"))
                .deliveryRadiusKm(new BigDecimal("10")).build()));
        when(catalogPort.checkRestaurantMembership(RESTAURANT_OWNER, RESTAURANT)).thenReturn(true);
        asAdmin();
        adminTariff.replace(new AdminDeliveryTariffController.TariffBody(
                List.of(new AdminDeliveryTariffController.DimensionRangeBody(0, 4,
                                cl.flashdrop.orders.domain.model.Vehicle.BICI, new BigDecimal("500")),
                        new AdminDeliveryTariffController.DimensionRangeBody(5, null,
                                cl.flashdrop.orders.domain.model.Vehicle.MOTO, new BigDecimal("900"))),
                List.of(new AdminDeliveryTariffController.DistanceRangeBody(BigDecimal.ZERO, new BigDecimal("2"),
                                new BigDecimal("1000")),
                        new AdminDeliveryTariffController.DistanceRangeBody(new BigDecimal("2"), null,
                                new BigDecimal("2500")))));
        adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 20, null));
        SecurityContextHolder.clearContext();
        clearInvocations(deliveryPort, eventPublisher);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticate(String userId, String... roles) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(userId, null,
                java.util.Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList()));
    }

    private static void asAdmin() {
        authenticate("1", "Cliente", "Restaurante", "Repartidor");
    }

    private CreateOrderCommand.CreateOrderCommandBuilder command(String key) {
        return CreateOrderCommand.builder().userId(clientUser).clientProfileAllowed(true)
                .address("Av. Providencia 1200").paymentMethod("Tarjeta").idempotencyKey(key)
                .deliveryLatitude(new BigDecimal("-33.4400")).deliveryLongitude(new BigDecimal("-70.6600"))
                .items(List.of(CreateOrderCommand.ItemRequest.builder().productId(productId).quantity(2).build()));
    }

    private CreatedOrderResult createAndPay() {
        CreatedOrderResult created = createOrder.execute(command(null).build());
        String tx = payments.findByOrderId(created.id()).get(0).getProviderTxId();
        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_ACTIVATED, confirmPayment.execute("FAKE", tx, true, "APPROVED"));
        return created;
    }

    private Order reload(UUID id) {
        return orders.findById(id).orElseThrow();
    }

    private void makeReady(UUID orderId) {
        updateStatus.execute(orderId, "Preparando", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
        updateStatus.execute(orderId, "Listo para retiro", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
    }

    // ------------------------------------------------------------------ pago y envio

    @Test
    void pagoAprobado_comercioAceptaDespues_iniciaPreparacionYFinalmenteRetiro() {
        CreatedOrderResult created = createAndPay();
        Order paid = reload(created.id());
        assertEquals(OrderStatus.NUEVO_PEDIDO, paid.getStatus());
        assertNull(paid.getAcceptedAt());
        assertNull(paid.getCourierDueAt());
        assertFalse(orders.findAvailableForDelivery(paid.getRestaurantId(), 50).stream()
                .anyMatch(order -> order.getId().equals(created.id())));

        assertThrows(Exception.class, () -> updateStatus.execute(created.id(), "Preparando", Set.of(Role.CLIENTE), clientUser));
        assertEquals(OrderStatus.NUEVO_PEDIDO, reload(created.id()).getStatus());

        updateStatus.execute(created.id(), "Preparando", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
        Order preparing = reload(created.id());
        assertEquals(OrderStatus.PREPARANDO, preparing.getStatus());
        assertNotNull(preparing.getAcceptedAt());
        assertNull(preparing.getCourierDueAt());
        assertFalse(orders.findAvailableForDelivery(preparing.getRestaurantId(), 50).stream()
                .anyMatch(order -> order.getId().equals(created.id())));

        updateStatus.execute(created.id(), "Listo para retiro", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
        Order ready = reload(created.id());
        assertTrue(orders.findAvailableForDelivery(ready.getRestaurantId(), 50).stream()
                .anyMatch(order -> order.getId().equals(created.id())));
        assertNotNull(ready.getCourierDueAt());
        assertEquals(preparing.getAcceptedAt(), ready.getAcceptedAt());
    }

    @Test
    void cotizacionYCreacionCobranElMismoEnvioParametrico() {
        QuoteOrderUseCase.OrderQuote quote = quoteOrder.execute(
                List.of(new QuoteOrderUseCase.Item(productId, 2)), new BigDecimal("-33.4400"), new BigDecimal("-70.6600"));
        // dimension 2 x 3 = 6 -> MOTO ($900) + ~1,1 km ($1.000)
        assertEquals(0, new BigDecimal("1900").compareTo(quote.delivery().deliveryFee()));
        assertEquals(cl.flashdrop.orders.domain.model.Vehicle.MOTO, quote.delivery().vehicle());
        assertEquals(0, new BigDecimal("11900").compareTo(quote.total()));

        CreatedOrderResult created = createOrder.execute(command(null).build());

        assertEquals("Pendiente de pago", created.status());
        assertEquals(0, quote.total().compareTo(created.total()));
        assertNotNull(created.paymentUrl());
        assertEquals(OrderStatus.PENDIENTE_PAGO, reload(created.id()).getStatus());
        // Nada llega a Delivery ni al broker hasta que el pago se aprueba.
        verifyNoInteractions(deliveryPort, eventPublisher);
    }

    @Test
    void pagoRechazado_seReintentaYAlAprobarse_esperaAceptacionDeLaTienda() {
        CreatedOrderResult created = createOrder.execute(command(null).build());
        String firstTx = payments.findByOrderId(created.id()).get(0).getProviderTxId();

        assertEquals(ConfirmPaymentUseCase.Outcome.PAYMENT_REJECTED,
                confirmPayment.execute("FAKE", firstTx, false, "REJECTED"));
        assertEquals(OrderStatus.PENDIENTE_PAGO, reload(created.id()).getStatus());
        verifyNoInteractions(deliveryPort);

        RetryPaymentUseCase.OpenPayment retry = retryPayment.execute(created.id(), clientUser);
        assertNotNull(retry.paymentUrl());
        List<Payment> all = payments.findByOrderId(created.id());
        assertEquals(2, all.size());
        assertEquals(PaymentStatus.PENDIENTE, all.get(0).getStatus());
        assertEquals(PaymentStatus.RECHAZADO, all.get(1).getStatus());

        assertEquals(ConfirmPaymentUseCase.Outcome.ORDER_ACTIVATED,
                confirmPayment.execute("FAKE", all.get(0).getProviderTxId(), true, "APPROVED"));

        Order paid = reload(created.id());
        assertEquals(OrderStatus.NUEVO_PEDIDO, paid.getStatus());
        assertNull(paid.getAcceptedAt());
        assertNull(paid.getCourierDueAt(), "la espera de repartidor no corre mientras se cocina");
        ArgumentCaptor<DeliveryRoute> route = ArgumentCaptor.forClass(DeliveryRoute.class);
        verify(deliveryPort).saveRoute(route.capture());
        assertEquals(created.id(), route.getValue().getOrderId());
        assertEquals(0, new BigDecimal("-33.4500").compareTo(route.getValue().getPickupLatitude()));
        assertTrue(route.getValue().getDistanceKm().doubleValue() > 1.0
                && route.getValue().getDistanceKm().doubleValue() < 1.3, "distancia calculada, no la por defecto");
        verify(eventPublisher).publish(eq("order.created"), any());

        // Un aviso repetido de la pasarela no vuelve a crear la ruta ni el evento.
        assertEquals(ConfirmPaymentUseCase.Outcome.ALREADY_CONFIRMED,
                confirmPayment.execute("FAKE", all.get(0).getProviderTxId(), true, "APPROVED"));
        verify(deliveryPort, times(1)).saveRoute(any());
    }

    @Test
    void efectivoSeRechazaYLaMismaLlaveDevuelveElMismoPedido() {
        assertThrows(OrderDomainException.class,
                () -> createOrder.execute(command(null).paymentMethod("Efectivo").build()));

        CreatedOrderResult first = createOrder.execute(command("llave-1").build());
        CreatedOrderResult again = createOrder.execute(command("llave-1").build());
        assertEquals(first.id(), again.id());
        assertEquals(1, payments.findByOrderId(first.id()).size());
    }

    /** Cobertura de despacho (PR #111): ya no se omiten las coordenadas ni el radio del local. */
    @Test
    void sinCoordenadasDeDestinoSeRechazaPorqueLaCoberturaSiempreSeValida() {
        OrderDomainException ex = assertThrows(OrderDomainException.class, () -> createOrder.execute(
                command(null).deliveryLatitude(null).deliveryLongitude(null).build()));
        assertTrue(ex.getMessage().contains("ubicación"), ex.getMessage());
    }

    @Test
    void unDestinoFueraDelRadioDelLocalSeRechaza() {
        // ~50 km al norte del local, que despacha hasta 10 km.
        OrderDomainException ex = assertThrows(OrderDomainException.class, () -> createOrder.execute(
                command(null).deliveryLatitude(new BigDecimal("-33.0000")).deliveryLongitude(new BigDecimal("-70.6600")).build()));
        assertTrue(ex.getMessage().contains("radio de despacho"), ex.getMessage());
    }

    @Test
    void sinTarifaCargadaSeCobraElEnvioDeRespaldoConLaCoberturaYaValidada() {
        asAdmin();
        adminTariff.replace(new AdminDeliveryTariffController.TariffBody(List.of(), List.of()));
        SecurityContextHolder.clearContext();

        CreatedOrderResult created = createOrder.execute(command(null).build());

        assertEquals(0, new BigDecimal("2500").compareTo(created.deliveryFee()));
    }

    // ------------------------------------------------------------------ pedidos sin repartidor

    @Test
    void unPedidoEnPreparandoNuncaSeCancelaPorFaltaDeRepartidor() {
        CreatedOrderResult created = createAndPay();
        updateStatus.execute(created.id(), "Preparando", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
        orders.resetCourierDeadline(created.id(), OffsetDateTime.now().minusHours(5));

        timeoutJobs.cancelCourierWaitTimeouts();

        assertEquals(OrderStatus.PREPARANDO, reload(created.id()).getStatus());
    }

    @Test
    void listoParaRetiroSinRepartidorSeCancelaPasadaLaEsperaYSeCierraLaRuta() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        Order ready = reload(created.id());
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, ready.getStatus());
        assertNotNull(ready.getCourierDueAt());
        assertTrue(ready.getCourierDueAt().isAfter(OffsetDateTime.now().plusMinutes(19)), "espera de 20 min");

        timeoutJobs.cancelCourierWaitTimeouts();
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, reload(created.id()).getStatus(), "todavia en plazo");

        orders.resetCourierDeadline(created.id(), OffsetDateTime.now().minusMinutes(1));
        timeoutJobs.cancelCourierWaitTimeouts();

        Order cancelled = reload(created.id());
        assertEquals(OrderStatus.CANCELADO, cancelled.getStatus());
        assertEquals("NO_COURIER", cancelled.getCancelReason());
        assertNotNull(cancelled.getCancelledAt());
        verify(deliveryPort).closeRoute(created.id(), "Cancelado");
    }

    @Test
    void siUnRepartidorTomaElPedidoAntesDelPlazoNoSeCancela() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        assertEquals(1, orders.claimOrders(List.of(created.id()), IdConverter.toUuid(9000L)));
        orders.resetCourierDeadline(created.id(), OffsetDateTime.now().minusMinutes(1));

        timeoutJobs.cancelCourierWaitTimeouts();

        assertEquals(OrderStatus.LISTO_PARA_RETIRO, reload(created.id()).getStatus());
        verify(deliveryPort, never()).closeRoute(any(), anyString());
    }

    @Test
    void siDeliveryFallaAlCancelarSeDeshaceYSeReintenta() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        orders.resetCourierDeadline(created.id(), OffsetDateTime.now().minusMinutes(1));
        doThrow(new IllegalStateException("delivery caido")).when(deliveryPort).closeRoute(any(), anyString());

        timeoutJobs.cancelCourierWaitTimeouts();
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, reload(created.id()).getStatus(), "la cancelacion se deshizo");

        doNothing().when(deliveryPort).closeRoute(any(), anyString());
        timeoutJobs.cancelCourierWaitTimeouts();
        assertEquals(OrderStatus.CANCELADO, reload(created.id()).getStatus(), "el siguiente ciclo la completa");
    }

    // ------------------------------------------------------------------ historial de estados (portal de soporte)

    private List<String> timeline(UUID orderId) {
        return history.findByOrderId(orderId).stream()
                .map(change -> (change.previousStatus() == null ? "-" : change.previousStatus().getValue())
                        + " > " + change.status().getValue() + " [" + change.actor() + "]")
                .toList();
    }

    @Test
    void elHistorialRegistraCadaCambioDelCicloDeVidaConQuienLoHizo() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());

        assertEquals(List.of(
                "- > Pendiente de pago [CLIENTE]",
                "Pendiente de pago > Nuevo pedido [SISTEMA]",
                "Nuevo pedido > Preparando [RESTAURANTE]",
                "Preparando > Listo para retiro [RESTAURANTE]"), timeline(created.id()));
        List<cl.flashdrop.orders.domain.model.StatusChange> changes = history.findByOrderId(created.id());
        for (int i = 1; i < changes.size(); i++) {
            assertFalse(changes.get(i).at().isBefore(changes.get(i - 1).at()), "del mas antiguo al mas nuevo");
        }
    }

    @Test
    void unCambioQueNoSeAplica_noDejaRegistro() {
        CreatedOrderResult created = createAndPay();

        assertThrows(Exception.class, () -> updateStatus.execute(
                created.id(), "Preparando", Set.of(Role.CLIENTE), clientUser));

        assertEquals(List.of(
                "- > Pendiente de pago [CLIENTE]",
                "Pendiente de pago > Nuevo pedido [SISTEMA]"), timeline(created.id()));
    }

    @Test
    void laCancelacionAutomaticaQuedaComoSistema_yUnaCancelacionDeshechaNoDejaRegistro() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        orders.resetCourierDeadline(created.id(), OffsetDateTime.now().minusMinutes(1));
        doThrow(new IllegalStateException("delivery caido")).when(deliveryPort).closeRoute(any(), anyString());

        timeoutJobs.cancelCourierWaitTimeouts();
        assertEquals("Preparando > Listo para retiro [RESTAURANTE]",
                timeline(created.id()).get(timeline(created.id()).size() - 1), "la cancelacion se deshizo con su registro");

        doNothing().when(deliveryPort).closeRoute(any(), anyString());
        timeoutJobs.cancelCourierWaitTimeouts();
        List<String> finalTimeline = timeline(created.id());
        assertEquals("Listo para retiro > Cancelado [SISTEMA]", finalTimeline.get(finalTimeline.size() - 1));
        assertEquals(5, finalTimeline.size());
    }

    @Test
    void elRechazoDelRestauranteQuedaConSuRol() {
        CreatedOrderResult created = createAndPay();
        updateStatus.execute(created.id(), "Preparando", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);
        updateStatus.execute(created.id(), "Rechazado", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);

        List<String> events = timeline(created.id());
        assertEquals("Preparando > Rechazado [RESTAURANTE]", events.get(events.size() - 1));
    }

    // ------------------------------------------------------------------ rechazo del restaurante

    @Test
    void elRestaurantePuedeRechazarEnPreparandoYSeCierraLaRuta() {
        CreatedOrderResult created = createAndPay();
        updateStatus.execute(created.id(), "Preparando", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);

        updateStatus.execute(created.id(), "Rechazado", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);

        assertEquals(OrderStatus.RECHAZADO, reload(created.id()).getStatus());
        verify(deliveryPort).closeRoute(created.id(), "Rechazado");
    }

    @Test
    void elRestaurantePuedeRechazarAunConRepartidorAsignadoYSeCancelaSuRuta() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        assertEquals(1, orders.claimOrders(List.of(created.id()), IdConverter.toUuid(9001L)));
        assertNotNull(reload(created.id()).getDeliveryId());

        updateStatus.execute(created.id(), "Rechazado", Set.of(Role.RESTAURANTE), RESTAURANT_OWNER);

        assertEquals(OrderStatus.RECHAZADO, reload(created.id()).getStatus());
        verify(deliveryPort).closeRoute(created.id(), "Rechazado");
    }

    @Test
    void elClienteNoPuedeCancelarUnPedidoQueYaTieneRepartidor() {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        orders.claimOrders(List.of(created.id()), IdConverter.toUuid(9002L));

        assertThrows(Exception.class,
                () -> updateStatus.execute(created.id(), "Cancelado", Set.of(Role.CLIENTE), clientUser));
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, reload(created.id()).getStatus());
    }

    // ------------------------------------------------------------------ liberacion por soporte

    private static final String AGENT = "Agente@FlashDrop.cl";
    private static final String REASON = "Repartidor bloqueado por soporte";

    private CreatedOrderResult assignedTo(long courier) {
        CreatedOrderResult created = createAndPay();
        makeReady(created.id());
        assertEquals(1, orders.claimOrders(List.of(created.id()), IdConverter.toUuid(courier)));
        return created;
    }

    @Test
    void soporteLiberaElPedido_loDejaDisponibleYRegistraAlAgente() {
        CreatedOrderResult created = assignedTo(9100L);
        UUID courier = IdConverter.toUuid(9100L);
        int historyRows = history.findByOrderId(created.id()).size();

        var result = supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON);

        assertFalse(result.alreadyReleased());
        Order after = reload(created.id());
        assertNull(after.getDeliveryId());
        assertEquals(OrderStatus.LISTO_PARA_RETIRO, after.getStatus());
        assertNotNull(after.getCourierDueAt(), "vuelve a esperar repartidor desde ahora");
        assertTrue(orders.findAvailableForDelivery(after.getRestaurantId(), 50).stream()
                .anyMatch(o -> o.getId().equals(created.id())));
        List<DeliveryOperation> ops = deliveryOperations.findByOrderId(created.id());
        assertEquals(1, ops.size());
        DeliveryOperation op = ops.get(0);
        assertEquals(DeliveryOperationState.SUCCEEDED, op.state());
        assertEquals(Role.SOPORTE, op.actorRole());
        assertEquals("agente@flashdrop.cl", op.actorEmail());
        assertEquals("key-1", op.idempotencyKey());
        assertEquals(0L, IdConverter.toLong(op.actorUserId()));
        assertEquals(courier, op.previousDeliveryId());
        verify(deliveryPort).releaseRoute(created.id(), courier);
        // La liberacion no es un cambio de estado: no entra al historial de estados.
        assertEquals(historyRows, history.findByOrderId(created.id()).size());
    }

    @Test
    void repetirLaLlamadaDespuesDeLiberar_respondeSinVolverALiberar_conLaMismaOOtraClave() {
        CreatedOrderResult created = assignedTo(9101L);
        UUID courier = IdConverter.toUuid(9101L);
        supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON);

        assertTrue(supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON).alreadyReleased());
        assertTrue(supportRelease.execute(created.id(), courier, AGENT, "key-2", REASON).alreadyReleased());

        verify(deliveryPort, times(1)).releaseRoute(created.id(), courier);
        assertEquals(1, deliveryOperations.findByOrderId(created.id()).size());
    }

    @Test
    void siDeliveryNoResponde_quedaPendiente_yUnReintentoConOtraClaveLaRetoma() {
        CreatedOrderResult created = assignedTo(9102L);
        UUID courier = IdConverter.toUuid(9102L);
        doThrow(new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Delivery no disponible"))
                .when(deliveryPort).releaseRoute(created.id(), courier);

        ExternalServiceException down = assertThrows(ExternalServiceException.class,
                () -> supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, down.getStatus());
        assertEquals(courier, reload(created.id()).getDeliveryId(), "sigue asignado hasta que delivery responda");
        assertEquals(DeliveryOperationState.PENDING, deliveryOperations.findByOrderId(created.id()).get(0).state());

        doNothing().when(deliveryPort).releaseRoute(created.id(), courier);
        var retry = supportRelease.execute(created.id(), courier, AGENT, "key-2", REASON);

        assertFalse(retry.alreadyReleased());
        assertNull(reload(created.id()).getDeliveryId());
        List<DeliveryOperation> ops = deliveryOperations.findByOrderId(created.id());
        assertEquals(1, ops.size(), "retoma la operacion pendiente, no crea otra");
        assertEquals(DeliveryOperationState.SUCCEEDED, ops.get(0).state());
        assertEquals("key-1", ops.get(0).idempotencyKey());
    }

    @Test
    void siLaLiberacionFallo_elReintentoConLaMismaClaveLaReabre_yConClaveNuevaCreaOtra() {
        CreatedOrderResult created = assignedTo(9103L);
        UUID courier = IdConverter.toUuid(9103L);
        doThrow(new ExternalServiceException(HttpStatus.CONFLICT, "route conflict"))
                .when(deliveryPort).releaseRoute(created.id(), courier);

        assertThrows(SupportConflictException.class,
                () -> supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON));
        assertEquals(DeliveryOperationState.FAILED, deliveryOperations.findByOrderId(created.id()).get(0).state());
        assertEquals(courier, reload(created.id()).getDeliveryId());

        // Clave nueva: otra operacion; tambien falla.
        assertThrows(SupportConflictException.class,
                () -> supportRelease.execute(created.id(), courier, AGENT, "key-2", REASON));
        assertEquals(2, deliveryOperations.findByOrderId(created.id()).size());

        // Misma clave que la primera, con delivery ya sano: reabre esa fila en vez de chocar con el indice unico.
        doNothing().when(deliveryPort).releaseRoute(created.id(), courier);
        var retry = supportRelease.execute(created.id(), courier, AGENT, "key-1", REASON);

        assertFalse(retry.alreadyReleased());
        assertNull(reload(created.id()).getDeliveryId());
        List<DeliveryOperation> ops = deliveryOperations.findByOrderId(created.id());
        assertEquals(2, ops.size());
        DeliveryOperation reopened = ops.stream().filter(o -> "key-1".equals(o.idempotencyKey())).findFirst().orElseThrow();
        assertEquals(DeliveryOperationState.SUCCEEDED, reopened.state());
        assertNull(reopened.failureCode());
    }

    @Test
    void noLiberaUnPedidoRetirado_nuncaAsignado_oDeOtroRepartidor() {
        CreatedOrderResult picked = assignedTo(9104L);
        orders.updateStatus(picked.id(), OrderStatus.RETIRADO);
        assertThrows(SupportConflictException.class, () -> supportRelease.execute(picked.id(),
                IdConverter.toUuid(9104L), AGENT, "key-1", REASON));
        assertEquals(IdConverter.toUuid(9104L), reload(picked.id()).getDeliveryId());

        CreatedOrderResult other = assignedTo(9105L);
        assertThrows(SupportConflictException.class, () -> supportRelease.execute(other.id(),
                IdConverter.toUuid(9999L), AGENT, "key-1", REASON));

        CreatedOrderResult unassigned = createAndPay();
        assertThrows(SupportConflictException.class, () -> supportRelease.execute(unassigned.id(),
                IdConverter.toUuid(9105L), AGENT, "key-1", REASON));
        assertTrue(deliveryOperations.findByOrderId(picked.id()).isEmpty());
        verify(deliveryPort, never()).releaseRoute(any(), any());
    }

    @Test
    void liberaUnPedidoAunNoListoParaRetiro_porqueUnRepartidorPuedeTomarloAntes() {
        CreatedOrderResult created = createAndPay();
        assertEquals(1, orders.claimOrders(List.of(created.id()), IdConverter.toUuid(9106L)));
        assertEquals(OrderStatus.NUEVO_PEDIDO, reload(created.id()).getStatus());

        supportRelease.execute(created.id(), IdConverter.toUuid(9106L), AGENT, "key-1", REASON);

        assertNull(reload(created.id()).getDeliveryId());
        assertEquals(OrderStatus.NUEVO_PEDIDO, reload(created.id()).getStatus());
    }

    @Test
    void dosLlamadasSimultaneas_dejanUnaSolaOperacion_ySinErrores() throws Exception {
        CreatedOrderResult created = assignedTo(9107L);
        UUID courier = IdConverter.toUuid(9107L);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> supportRelease.execute(created.id(), courier, AGENT, "key-a", REASON));
            var second = pool.submit(() -> supportRelease.execute(created.id(), courier, AGENT, "key-b", REASON));
            first.get(30, java.util.concurrent.TimeUnit.SECONDS);
            second.get(30, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertNull(reload(created.id()).getDeliveryId());
        List<DeliveryOperation> ops = deliveryOperations.findByOrderId(created.id());
        assertEquals(1, ops.size());
        assertEquals(DeliveryOperationState.SUCCEEDED, ops.get(0).state());
    }

    // ------------------------------------------------------------------ buscador de soporte

    private SupportOrderSearchPort.Page searchOf(SupportOrderSearchPort.Filter filter, int page, int size) {
        return supportSearch.search(filter, page, size);
    }

    private SupportOrderSearchPort.Filter onlyClient(UUID... clientIds) {
        return new SupportOrderSearchPort.Filter(null, null, null, null, null, null, List.of(clientIds));
    }

    private UUID clientOf(UUID orderId) {
        return reload(orderId).getClientId();
    }

    @Test
    void buscador_porCodigo_devuelveElPedidoConSusDatosSinDireccion() {
        CreatedOrderResult created = createAndPay();
        Order order = reload(created.id());

        var page = searchOf(new SupportOrderSearchPort.Filter(created.id(), null, null, null, null, null, null), 0, 20);

        assertEquals(1, page.totalElements());
        SupportOrderRow row = page.rows().get(0);
        assertEquals(created.id(), row.orderId());
        assertEquals(OrderStatus.NUEVO_PEDIDO, row.status());
        assertEquals(order.getRestaurantId(), row.restaurantId());
        assertEquals(order.getClientId(), row.clientId());
        assertEquals(0, order.getTotal().compareTo(row.total()));
        assertNull(row.courierId());
        assertNull(row.cancelReason());
        // El perfil de cliente resuelve a su usuario, que es lo que luego se manda a Auth por nombre.
        assertEquals(clientUser, clientPort.findUserIdsByClientIds(List.of(row.clientId())).get(row.clientId()));
        assertEquals(List.of(row.clientId()), clientPort.findClientIdsByUserIds(List.of(clientUser)));
    }

    @Test
    void buscador_porCliente_ordenaDelMasNuevoAlMasAntiguo_ypagina() {
        CreatedOrderResult first = createAndPay();
        UUID client = clientOf(first.id());
        CreatedOrderResult second = createOrder.execute(command("search-second").build());
        CreatedOrderResult third = createOrder.execute(command("search-third").build());

        var all = searchOf(onlyClient(client), 0, 20);
        assertEquals(3, all.totalElements());
        var ids = all.rows().stream().map(SupportOrderRow::orderId).toList();
        assertEquals(List.of(third.id(), second.id(), first.id()), ids, "createdAt desc y luego id desc");

        var firstPage = searchOf(onlyClient(client), 0, 2);
        var secondPage = searchOf(onlyClient(client), 1, 2);
        assertEquals(3, firstPage.totalElements());
        assertEquals(List.of(third.id(), second.id()), firstPage.rows().stream().map(SupportOrderRow::orderId).toList());
        assertEquals(List.of(first.id()), secondPage.rows().stream().map(SupportOrderRow::orderId).toList());
        assertTrue(searchOf(onlyClient(client), 5, 2).rows().isEmpty());
    }

    @Test
    void buscador_porEstado_yPorFechas_conDesdeIncluidoYHastaExcluido() {
        CreatedOrderResult paid = createAndPay();
        UUID client = clientOf(paid.id());
        CreatedOrderResult unpaid = createOrder.execute(command("search-unpaid").build());

        var pending = searchOf(new SupportOrderSearchPort.Filter(null, OrderStatus.PENDIENTE_PAGO, null, null, null, null,
                List.of(client)), 0, 20);
        assertEquals(List.of(unpaid.id()), pending.rows().stream().map(SupportOrderRow::orderId).toList());
        assertTrue(searchOf(new SupportOrderSearchPort.Filter(null, OrderStatus.ENTREGADO, null, null, null, null,
                List.of(client)), 0, 20).rows().isEmpty());

        OffsetDateTime at = reload(paid.id()).getCreatedAt();
        assertEquals(1, searchOf(new SupportOrderSearchPort.Filter(paid.id(), null, at, null, null, null, null), 0, 20)
                .totalElements(), "from se incluye");
        assertEquals(0, searchOf(new SupportOrderSearchPort.Filter(paid.id(), null, null, at, null, null, null), 0, 20)
                .totalElements(), "to se excluye");
        assertEquals(1, searchOf(new SupportOrderSearchPort.Filter(paid.id(), null, at.minusSeconds(1), at.plusSeconds(1),
                null, null, null), 0, 20).totalElements());
        assertEquals(0, searchOf(new SupportOrderSearchPort.Filter(paid.id(), null, at.plusSeconds(1), null, null, null, null),
                0, 20).totalElements());
    }

    @Test
    void buscador_porRepartidorYEstadoCancelado_ymuestraElMotivo() {
        CreatedOrderResult created = assignedTo(9200L);
        CreatedOrderResult other = assignedTo(9201L);
        orders.updateStatus(created.id(), OrderStatus.CANCELADO);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                orders.recordCancellationReason(created.id(),
                        cl.flashdrop.orders.domain.model.CancellationReason.ANULADO_TRAS_RETIRO,
                        "Accidente en el camino", OffsetDateTime.now()));
        orders.updateStatus(other.id(), OrderStatus.CANCELADO);
        UUID courier = IdConverter.toUuid(9200L);

        var failed = searchOf(new SupportOrderSearchPort.Filter(null, OrderStatus.CANCELADO, null, null, null, courier, null),
                0, 20);

        assertEquals(List.of(created.id()), failed.rows().stream().map(SupportOrderRow::orderId).toList());
        SupportOrderRow row = failed.rows().get(0);
        assertEquals(courier, row.courierId());
        assertEquals("ANULADO_TRAS_RETIRO", row.cancelReason());
        assertEquals("Accidente en el camino", row.cancelReasonText());
        assertTrue(searchOf(new SupportOrderSearchPort.Filter(null, OrderStatus.ENTREGADO, null, null, null, courier, null),
                0, 20).rows().isEmpty());
    }

    @Test
    void buscador_porComercio_yConListaVaciaDeClientes_noDevuelveNada() {
        CreatedOrderResult created = createAndPay();
        UUID restaurant = reload(created.id()).getRestaurantId();

        var byRestaurant = searchOf(new SupportOrderSearchPort.Filter(created.id(), null, null, null, restaurant, null, null), 0, 20);
        assertEquals(1, byRestaurant.totalElements());
        assertEquals(0, searchOf(new SupportOrderSearchPort.Filter(created.id(), null, null, null,
                IdConverter.toUuid(424242L), null, null), 0, 20).totalElements());
        assertEquals(0, searchOf(new SupportOrderSearchPort.Filter(created.id(), null, null, null, null, null, List.of()), 0, 20)
                .totalElements(), "una lista vacia de clientes no es 'sin filtro'");
    }

    @Test
    void buscador_combinaTodosLosFiltros() {
        CreatedOrderResult created = assignedTo(9202L);
        Order order = reload(created.id());

        var page = searchOf(new SupportOrderSearchPort.Filter(created.id(), OrderStatus.LISTO_PARA_RETIRO,
                order.getCreatedAt().minusMinutes(1), order.getCreatedAt().plusMinutes(1), order.getRestaurantId(),
                IdConverter.toUuid(9202L), List.of(order.getClientId())), 0, 20);

        assertEquals(1, page.totalElements());
        assertEquals(0, searchOf(new SupportOrderSearchPort.Filter(created.id(), OrderStatus.LISTO_PARA_RETIRO,
                order.getCreatedAt().minusMinutes(1), order.getCreatedAt().plusMinutes(1), order.getRestaurantId(),
                IdConverter.toUuid(9203L), List.of(order.getClientId())), 0, 20).totalElements());
    }

    // ------------------------------------------------------------------ metricas de soporte

    private void inTx(Runnable action) {
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(tx -> action.run());
    }

    private CreatedOrderResult paidAndRejected(cl.flashdrop.orders.domain.model.CancellationReason reason) {
        CreatedOrderResult created = createAndPay();
        orders.updateStatus(created.id(), OrderStatus.RECHAZADO);
        if (reason != null) {
            inTx(() -> orders.recordRejectionReason(created.id(), reason, null, OffsetDateTime.now()));
        }
        return created;
    }

    @Test
    void metricas_cuentanSoloPedidosPagados_yClasificanRechazosYCancelaciones() throws Exception {
        // Cada prueba comparte la base: el periodo [antes, despues) deja fuera los pedidos de las demas.
        OffsetDateTime before = OffsetDateTime.now().minusNanos(1_000);

        CreatedOrderResult delivered = createAndPay();
        orders.updateStatus(delivered.id(), OrderStatus.ENTREGADO);
        paidAndRejected(null);                                                     // rechazo sin motivo
        paidAndRejected(cl.flashdrop.orders.domain.model.CancellationReason.SIN_STOCK);
        paidAndRejected(cl.flashdrop.orders.domain.model.CancellationReason.SIN_STOCK);
        CreatedOrderResult cancelledAfterPaying = createAndPay();                  // cancelado tras pagar, sin motivo
        orders.updateStatus(cancelledAfterPaying.id(), OrderStatus.CANCELADO);
        CreatedOrderResult noStore = createAndPay();                               // la tienda no respondio
        inTx(() -> assertTrue(orders.cancelStoreTimeout(noStore.id(), OrderStatus.NUEVO_PEDIDO,
                cl.flashdrop.orders.domain.model.CancellationReason.NO_STORE_RESPONSE, OffsetDateTime.now())));

        // Nunca se pagaron: no cuentan.
        CreatedOrderResult cancelledBeforePaying = createOrder.execute(command("m-cancelled-unpaid").build());
        orders.updateStatus(cancelledBeforePaying.id(), OrderStatus.CANCELADO);
        CreatedOrderResult expired = createOrder.execute(command("m-expired").build());
        orders.updateStatus(expired.id(), OrderStatus.CANCELADO);
        inTx(() -> orders.recordCancellationReason(expired.id(),
                cl.flashdrop.orders.domain.model.CancellationReason.PAGO_VENCIDO, null, OffsetDateTime.now()));
        createOrder.execute(command("m-pending").build());

        OffsetDateTime after = OffsetDateTime.now().plusSeconds(1);
        var m = supportMetrics.execute(7, before, after);

        assertEquals(6, m.totalOrders(), "entregado + 3 rechazados + cancelado tras pagar + sin respuesta del comercio");
        assertEquals(3, m.rejectedOrders());
        assertEquals(2, m.cancelledOrders());
        assertEquals(new java.math.BigDecimal("0.5000"), m.rejectionRate());
        assertEquals(List.of(new cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_STOCK", 2),
                        new cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_MOTIVO", 1)),
                m.rejectionReasons());
        assertEquals(List.of(new cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.ReasonCount("NO_STORE_RESPONSE", 1),
                        new cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase.ReasonCount("SIN_MOTIVO", 1)),
                m.cancelReasons());
    }

    @Test
    void metricas_comercioSinPedidos_devuelveCeros_yLosLimitesDeFechaSonDesdeIncluidoYHastaExcluido() {
        var empty = supportMetrics.execute(987654, null, null);
        assertEquals(0, empty.totalOrders());
        assertEquals(0, java.math.BigDecimal.ZERO.compareTo(empty.rejectionRate()));

        CreatedOrderResult created = createAndPay();
        OffsetDateTime at = reload(created.id()).getCreatedAt();
        // Otras pruebas dejan pedidos en la base: se compara el mismo periodo con y sin el pedido de este instante.
        OffsetDateTime wide = at.minusDays(1);
        OffsetDateTime end = at.plusSeconds(5);
        OffsetDateTime justAfter = at.plusNanos(1_000);
        assertEquals(1, supportMetrics.execute(7, wide, justAfter).totalOrders()
                - supportMetrics.execute(7, wide, at).totalOrders(), "to se excluye");
        assertEquals(1, supportMetrics.execute(7, at, end).totalOrders()
                - supportMetrics.execute(7, justAfter, end).totalOrders(), "from se incluye");
    }

    // ------------------------------------------------------------------ administrador

    @Test
    void soloElAdministradorEditaLosPlazosYLaTarifa() {
        authenticate("2", "Cliente", "Restaurante");
        assertThrows(AccessDeniedException.class, () -> adminPolicy.get());
        assertThrows(AccessDeniedException.class, () -> adminTariff.get());

        asAdmin();
        adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 35, null));
        assertEquals(35, adminPolicy.get().getData().courierWaitMinutes());
        adminPolicy.replace(new AdminOrderPolicyController.PolicyBody(15, 5, 20, null));
    }

    @Test
    void lasMigracionesDejanLosPlazosGlobalesIniciales() {
        asAdmin();
        AdminOrderPolicyController.PolicyBody policy = adminPolicy.get().getData();
        assertEquals(15, policy.paymentExpirationMinutes());
        assertEquals(20, policy.courierWaitMinutes());
    }
}
