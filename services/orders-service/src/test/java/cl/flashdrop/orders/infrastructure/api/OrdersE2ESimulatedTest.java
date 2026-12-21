package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.OrderEnricher;
import cl.flashdrop.orders.application.dto.CreatedOrderResult;
import cl.flashdrop.orders.application.usecase.*;
import cl.flashdrop.orders.domain.port.EventPublisherPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.AuthHttpClientAdapter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.CatalogHttpClientAdapter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.DeliveryHttpClientAdapter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.supabase.SupabaseRestClientAdapter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.supabase.SupabaseRestOrderRepositoryAdapter;
import cl.flashdrop.orders.infrastructure.api.dto.request.ClaimDeliveryRequest;
import cl.flashdrop.orders.infrastructure.api.dto.request.CreateOrderRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.OrderDetailResponse;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Validación E2E Simulada de Orders Service — camino LEGACY/Supabase.
 *
 * <p>Prueba el flujo completo (CreateOrder -> Claim -> GetOrderDetail)
 * conectando los adaptadores reales de Orders (HTTP y PostgREST) hacia
 * servidores WireMock que simulan Catalog, Auth, Delivery y Supabase DB.</p>
 *
 * <p><b>Alcance (auditoría 2026-09-04, GAP-02):</b> esta prueba ejercita deliberadamente
 * {@code SupabaseRestClientAdapter}/{@code SupabaseRestOrderRepositoryAdapter} (perfil
 * {@code supabase}, legacy/transición) — NO el camino de producción migrado
 * ({@code JpaOrderRepositoryAdapter}/{@code JpaClientAdapter}, perfil {@code postgres},
 * activo por defecto). Se conserva como cobertura de compatibilidad del flujo de negocio
 * end-to-end contra un adapter HTTP genérico, pero la evidencia de que la arquitectura
 * migrada (JPA + PostgreSQL propio) funciona vive en
 * {@code JpaOrderRepositoryAdapterTest}/{@code JpaClientAdapterTest} (Testcontainers).</p>
 */
class OrdersE2ESimulatedTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private OrderController orderController;
    private DeliveryController deliveryController;

    private static final String API_KEY = "test-internal-key";
    private static final UUID USER_UUID = IdConverter.toUuid(1L);
    private static final UUID ORDER_UUID = IdConverter.toUuid(501L);
    // GAP-04 + alineación con catalog/auth: CreateOrderRequest.userId / productId son Long
    // en el wire (mismo numero que emite catalog para productId y auth para userId), no
    // UUID. Los internos (USER_UUID) son UUID del dominio Orders. Ver detalle en el fix de
    // wire shape y CreateOrderRequest.java Javadoc.
    private static final long USER_ID = 1L;
    private static final long PRODUCT_ID = 101L;

    @BeforeEach
    void setUp() {
        wireMock.resetAll();

        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .build();

        // 1. Client REST para servicios internos (Catalog, Auth, Delivery)
        RestClient internalRestClient = RestClient.builder().requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory())
                .requestFactory(new JdkClientHttpRequestFactory(httpClient))
                .baseUrl("http://localhost:" + wireMock.getPort())
                .defaultHeader("X-Internal-Api-Key", API_KEY)
                .defaultHeader("Accept", "application/json")
                .defaultHeader("Content-Type", "application/json")
                .build();

        // 2. Client REST para PostgREST (Supabase BD propia)
        RestClient supabaseRestClient = RestClient.builder().requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory())
                .requestFactory(new JdkClientHttpRequestFactory(httpClient))
                .baseUrl("http://localhost:" + wireMock.getPort() + "/rest/v1")
                .defaultHeader("apikey", "test-role-key")
                .defaultHeader("Authorization", "Bearer test-role-key")
                .defaultHeader("Accept", "application/json")
                .defaultHeader("Content-Type", "application/json")
                .build();

        CatalogHttpClientAdapter catalogAdapter = new CatalogHttpClientAdapter(internalRestClient);
        AuthHttpClientAdapter authAdapter = new AuthHttpClientAdapter(internalRestClient);
        DeliveryHttpClientAdapter deliveryAdapter = new DeliveryHttpClientAdapter(internalRestClient);

        SupabaseRestClientAdapter clientAdapter = new SupabaseRestClientAdapter(supabaseRestClient, authAdapter);
        SupabaseRestOrderRepositoryAdapter orderRepositoryAdapter = new SupabaseRestOrderRepositoryAdapter(supabaseRestClient);
        EventPublisherPort eventPublisher = mock(EventPublisherPort.class);
        cl.flashdrop.orders.domain.port.PaymentRepositoryPort paymentRepository =
                mock(cl.flashdrop.orders.domain.port.PaymentRepositoryPort.class);
        org.mockito.Mockito.when(paymentRepository.save(org.mockito.ArgumentMatchers.any(cl.flashdrop.orders.domain.model.Payment.class))).thenAnswer(i -> i.getArgument(0));
        cl.flashdrop.orders.domain.port.PaymentGatewayPort paymentGateway =
                mock(cl.flashdrop.orders.domain.port.PaymentGatewayPort.class);
        org.mockito.Mockito.when(paymentGateway.providerName()).thenReturn("FAKE");
        org.mockito.Mockito.when(paymentGateway.createSession(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(
                new cl.flashdrop.orders.domain.port.PaymentGatewayPort.PaymentSession("tx-e2e", "fake://flashdrop-pay/tx-e2e"));
        cl.flashdrop.orders.application.service.OrderPolicyResolver policyResolver =
                mock(cl.flashdrop.orders.application.service.OrderPolicyResolver.class);
        org.mockito.Mockito.when(policyResolver.effectiveFor(org.mockito.ArgumentMatchers.any())).thenReturn(new cl.flashdrop.orders.domain.model.OrderPolicy.Effective(15, 10, 5));

        cl.flashdrop.orders.domain.port.DeliveryTariffRepositoryPort tariffRepository =
                mock(cl.flashdrop.orders.domain.port.DeliveryTariffRepositoryPort.class);
        org.mockito.Mockito.when(tariffRepository.find()).thenReturn(cl.flashdrop.orders.domain.model.DeliveryTariff.empty());
        CreateOrderUseCase createOrderUseCase = new CreateOrderUseCase(
                orderRepositoryAdapter, catalogAdapter, clientAdapter,
                new cl.flashdrop.orders.infrastructure.adapter.outbound.code.HmacDeliveryCodeAdapter("e2e-secret"),
                new cl.flashdrop.orders.application.service.DeliveryFeeCalculator(
                        tariffRepository, new cl.flashdrop.orders.infrastructure.adapter.outbound.geo.HaversineDistanceCalculator(),
                        BigDecimal.valueOf(2500), 1),
                paymentRepository, paymentGateway, policyResolver, java.time.Clock.systemUTC(),
                mock(org.springframework.transaction.PlatformTransactionManager.class),
                mock(cl.flashdrop.orders.domain.port.OrderStatusHistoryPort.class));
        ReflectionTestUtils.setField(createOrderUseCase, "defaultDistanceKm", BigDecimal.valueOf(3.2));
        ReflectionTestUtils.setField(createOrderUseCase, "defaultEstimatedMinutes", 20);

        UpdateOrderStatusUseCase updateOrderStatusUseCase = new UpdateOrderStatusUseCase(
                orderRepositoryAdapter, deliveryAdapter, eventPublisher, catalogAdapter, clientAdapter,
                org.mockito.Mockito.mock(cl.flashdrop.orders.application.service.OrderPolicyResolver.class),
                java.time.Clock.systemUTC(), mock(cl.flashdrop.orders.domain.port.OrderStatusHistoryPort.class));
        ReflectionTestUtils.setField(updateOrderStatusUseCase, "statusUpdatedRoutingKey", "order.status.updated");

        ListOrdersUseCase listOrdersUseCase = new ListOrdersUseCase(
                orderRepositoryAdapter, catalogAdapter, clientAdapter, new OrderEnricher(catalogAdapter, clientAdapter));

        GetOrderDetailUseCase getOrderDetailUseCase = new GetOrderDetailUseCase(
                orderRepositoryAdapter, catalogAdapter, clientAdapter, deliveryAdapter, new OrderEnricher(catalogAdapter, clientAdapter),
                new cl.flashdrop.orders.infrastructure.adapter.outbound.code.HmacDeliveryCodeAdapter("e2e-secret"));

        ClaimDeliveryOrdersUseCase claimDeliveryOrdersUseCase = new ClaimDeliveryOrdersUseCase(
                orderRepositoryAdapter, deliveryAdapter);
        ReflectionTestUtils.setField(claimDeliveryOrdersUseCase, "maxClaimPerRoute", 3);

        CurrentUserResolver currentUserResolver = new CurrentUserResolver();
        ListAvailableOrdersUseCase listAvailableOrdersUseCase = new ListAvailableOrdersUseCase(
                orderRepositoryAdapter, new OrderEnricher(catalogAdapter, clientAdapter));
        orderController = new OrderController(createOrderUseCase, getOrderDetailUseCase, listOrdersUseCase,
                updateOrderStatusUseCase, null, currentUserResolver, listAvailableOrdersUseCase);
        deliveryController = new DeliveryController(claimDeliveryOrdersUseCase, currentUserResolver);

        // GAP-04/GAP-03: OrderController.createOrder() y DeliveryController.claimOrders()
        // ahora resuelven el userId desde el JWT autenticado (CurrentUserResolver), no del
        // body. USER_UUID = IdConverter.toUuid(1L) simula al mismo usuario "1" que antes
        // se enviaba en el body de ambos requests.
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("1", null,
                        List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_Cliente"))));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldExecuteSimulatedE2EFlowSuccessfully() {
        // ====================================================================
        // STUBS WIREMOCK
        // ====================================================================

        // 1. Catalog (C-1): GET /api/internal/products?ids=101
        wireMock.stubFor(get(urlPathMatching("/api/internal/products"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":101,\"restaurantId\":7,\"name\":\"Burger\",\"description\":\"Delicious\",\"image\":\"img.jpg\",\"price\":1000,\"isAvailable\":true}]")));

        // 2. Catalog (C-2): GET /api/internal/restaurants/7
        wireMock.stubFor(get(urlEqualTo("/api/internal/restaurants/7"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":7,\"name\":\"Burgers House\",\"address\":\"Los Leones 300\",\"userId\":42,\"latitude\":-33.45,\"longitude\":-70.66,\"deliveryRadiusKm\":5}")));

        // 3. Auth (C-4): GET /api/internal/users/1
        wireMock.stubFor(get(urlEqualTo("/api/internal/users/1"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":1,\"name\":\"Maria\",\"lastName\":\"Perez\",\"email\":\"maria@test.com\",\"phone\":\"+56912345678\"}")));

        // 4. Delivery (C-6): POST /api/internal/routes
        wireMock.stubFor(post(urlEqualTo("/api/internal/routes"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse().withStatus(201)));

        // 5. Delivery (C-5): GET /api/internal/delivery-persons?userId=1
        // Respuesta real envuelta en ApiResponse{success,message,data} (ver GAP-01, §9 de
        // TEAM_INTERNAL_API_CONTRACTS.md).
        wireMock.stubFor(get(urlPathEqualTo("/api/internal/delivery-persons"))
                .withQueryParam("userId", equalTo("1"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"success\":true,\"message\":null,\"data\":{\"id\":9,\"userId\":\"1\",\"vehicle\":\"MOTO\"}}")));

        // 6. Delivery (C-7): PATCH /api/internal/routes/order/501/status
        // PR-orders-claim (spec FR-3): el claim YA NO sincroniza la ruta (no muta estado).
        // El stub se deja para verificar abajo que NO se llama.
        wireMock.stubFor(patch(urlPathEqualTo("/api/internal/routes/order/501/status"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"success\":true,\"message\":null,\"data\":{}}")));

        // 7. Supabase (BD propia Orders PostgREST Stubs)
        // GET /client
        wireMock.stubFor(get(urlPathMatching("/rest/v1/client"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":10,\"user_id\":1,\"created_at\":\"2026-08-22T00:00:00Z\"}]")));

        // POST /orders
        wireMock.stubFor(post(urlEqualTo("/rest/v1/orders"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":501,\"client_id\":10,\"restaurant_id\":7,\"delivery_id\":null,\"status\":\"Nuevo pedido\",\"address\":\"Av. Providencia 1200\",\"subtotal\":2000,\"delivery_fee\":2500,\"total\":4500,\"payment_method\":\"Tarjeta\",\"created_at\":\"2026-08-22T00:00:00Z\"}]")));

        // POST /order_items
        wireMock.stubFor(post(urlEqualTo("/rest/v1/order_items"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":1001,\"order_id\":501,\"product_id\":101,\"quantity\":2,\"unit_price\":1000,\"total\":2000}]")));

        // GET /orders?delivery_id=... (count active)
        wireMock.stubFor(get(urlPathMatching("/rest/v1/orders"))
                .withQueryParam("delivery_id", equalTo("eq.9"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        // GET /orders?id=in.(501) (findByIdsForClaim)
        wireMock.stubFor(get(urlPathMatching("/rest/v1/orders"))
                .withQueryParam("id", equalTo("in.(501)"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":501,\"client_id\":10,\"restaurant_id\":7,\"delivery_id\":null,\"status\":\"Nuevo pedido\",\"address\":\"Av. Providencia 1200\",\"subtotal\":2000,\"delivery_fee\":2500,\"total\":4500,\"payment_method\":\"Tarjeta\",\"created_at\":\"2026-08-22T00:00:00Z\"}]")));

        // PATCH /orders (claim update)
        // PostgREST con Prefer: return=representation devuelve las filas actualizadas (claim atomico).
        wireMock.stubFor(patch(urlPathMatching("/rest/v1/orders"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":501}]")));

        // GET /orders?id=eq.501 (getOrderDetail final)
        wireMock.stubFor(get(urlPathMatching("/rest/v1/orders"))
                .withQueryParam("id", equalTo("eq.501"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":501,\"client_id\":10,\"restaurant_id\":7,\"delivery_id\":9,\"status\":\"Nuevo pedido\",\"address\":\"Av. Providencia 1200\",\"subtotal\":2000,\"delivery_fee\":2500,\"total\":4500,\"payment_method\":\"Tarjeta\",\"created_at\":\"2026-08-22T00:00:00Z\"}]")));

        // GET /order_items?order_id=eq.501
        wireMock.stubFor(get(urlPathMatching("/rest/v1/order_items"))
                .withQueryParam("order_id", equalTo("eq.501"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":1001,\"order_id\":501,\"product_id\":101,\"quantity\":2,\"unit_price\":1000,\"total\":2000}]")));


        // ====================================================================
        // PASO 1: CREAR UN PEDIDO (POST /api/orders)
        // ====================================================================
        CreateOrderRequest createReq = new CreateOrderRequest();
        createReq.setUserId(USER_ID);
        createReq.setAddress("Av. Providencia 1200");
        createReq.setPaymentMethod("Tarjeta");
        createReq.setProductId(PRODUCT_ID);
        createReq.setQuantity(2);
        createReq.setLatitude(new BigDecimal("-33.44"));
        createReq.setLongitude(new BigDecimal("-70.66"));

        ApiResponse<CreatedOrderResult> createResponse = orderController.createOrder(createReq, null);

        assertNotNull(createResponse);
        assertTrue(createResponse.isSuccess());
        assertNotNull(createResponse.getData());
        assertEquals(ORDER_UUID, createResponse.getData().id());
        assertEquals(0, BigDecimal.valueOf(4500).compareTo(createResponse.getData().total()));


        // ====================================================================
        // PASO 2: RECLAMAR EL PEDIDO (POST /api/delivery/claim)
        // ====================================================================
        ClaimDeliveryRequest claimReq = new ClaimDeliveryRequest();
        claimReq.setDeliveryPersonId(USER_UUID);
        claimReq.setOrderId(ORDER_UUID);

        ApiResponse<Void> claimResponse = deliveryController.claimOrders(claimReq);

        assertNotNull(claimResponse);
        assertTrue(claimResponse.isSuccess());
        assertEquals("Pedido reclamado", claimResponse.getMessage());


        // ====================================================================
        // PASO 3: CONSULTAR DETALLE DEL PEDIDO (GET /api/orders/{id})
        // ====================================================================
        ApiResponse<OrderDetailResponse> detailResponse = orderController.getOrderDetail(ORDER_UUID.toString());

        assertNotNull(detailResponse);
        assertTrue(detailResponse.isSuccess());
        OrderDetailResponse detail = detailResponse.getData();
        assertNotNull(detail);
        assertEquals(ORDER_UUID, detail.getId());
        // PR-orders-claim: tras el claim el pedido conserva su estado (no pasa a "En camino").
        assertEquals("Nuevo pedido", detail.getStatus());
        assertNotNull(detail.getClient());
        assertEquals("Maria Perez", detail.getClient().getName());
        assertEquals("maria@test.com", detail.getClient().getEmail());
        assertNotNull(detail.getRestaurant());
        assertEquals("Burgers House", detail.getRestaurant().getName());


        // ====================================================================
        // VERIFICACIONES HTTP HACIA WIREMOCK
        // ====================================================================
        wireMock.verify(getRequestedFor(urlPathMatching("/api/internal/products"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY)));

        wireMock.verify(getRequestedFor(urlEqualTo("/api/internal/restaurants/7"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY)));

        // La ruta de entrega ya no nace al crear el pedido sino al aprobarse el pago.
        wireMock.verify(0, postRequestedFor(urlEqualTo("/api/internal/routes")));

        wireMock.verify(getRequestedFor(urlPathEqualTo("/api/internal/delivery-persons"))
                .withQueryParam("userId", equalTo("1"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY)));

        // PR-orders-claim: el claim solo persiste delivery_id — no toca status ni la ruta.
        wireMock.verify(patchRequestedFor(urlPathMatching("/rest/v1/orders"))
                .withRequestBody(matchingJsonPath("$.delivery_id", equalTo("9")))
                .withRequestBody(notContaining("\"status\"")));
        wireMock.verify(0, patchRequestedFor(urlPathEqualTo("/api/internal/routes/order/501/status")));

        wireMock.verify(getRequestedFor(urlEqualTo("/api/internal/users/1"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY)));
    }
}
