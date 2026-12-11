package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.command.CreateOrderCommand;
import cl.flashdrop.orders.application.dto.CreatedOrderResult;
import cl.flashdrop.orders.application.dto.DeliveryCodeVerification;
import cl.flashdrop.orders.application.usecase.CreateOrderUseCase;
import cl.flashdrop.orders.application.usecase.GetOrderDetailUseCase;
import cl.flashdrop.orders.application.usecase.ListAvailableOrdersUseCase;
import cl.flashdrop.orders.application.usecase.ListOrdersUseCase;
import cl.flashdrop.orders.application.usecase.OrderListQuery;
import cl.flashdrop.orders.application.usecase.UpdateOrderStatusUseCase;
import cl.flashdrop.orders.application.usecase.VerifyDeliveryCodeUseCase;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.dto.request.CreateOrderRequest;
import cl.flashdrop.orders.infrastructure.api.dto.request.DeliverOrderRequest;
import cl.flashdrop.orders.infrastructure.api.dto.request.UpdateOrderStatusRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.AvailableDeliveryOrderResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.DeliveryCodeErrorResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.OrderDetailResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.OrderListResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Controlador REST para la gestión de Pedidos.
 *
 * Mapea los endpoints expuestos en '/api/orders' respetando
 * la estructura de entrada y salida JSON del sistema original.
 *
 * <p><b>GAP-04 (auditoría 2026-09-04):</b> {@code /api/orders/**} ya exigía JWT
 * ({@code SecurityConfig}), pero ningún handler comprobaba que el {@code userId}
 * recibido en el body/query realmente correspondiera al usuario autenticado. Se cierra
 * para los dos puntos donde ese campo existe y es explotable:
 * <ul>
 *   <li>{@code createOrder}: el {@code userId} del pedido pasa a ser SIEMPRE el del JWT,
 *       nunca el del body (que se ignora para este propósito).</li>
 *   <li>{@code listOrders}: si se envía {@code user_id}, debe coincidir con el del JWT
 *       (403 si no); sin {@code user_id} se preserva el comportamiento existente
 *       (lista completa) — ver informe de auditoría, sección de riesgos residuales.</li>
 * </ul>
 * {@code getOrderDetail} no recibe ningún {@code userId} suplantable en su request; no se
 * le agregó un modelo de ownership nuevo que MIGRATION_PLAN.md no define.
 * {@code updateOrderStatus} sí tiene ownership desde PR-orders-status-authz (ver su Javadoc).</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final CreateOrderUseCase createOrderUseCase;
    private final GetOrderDetailUseCase getOrderDetailUseCase;
    private final ListOrdersUseCase listOrdersUseCase;
    private final UpdateOrderStatusUseCase updateOrderStatusUseCase;
    private final VerifyDeliveryCodeUseCase verifyDeliveryCodeUseCase;
    private final CurrentUserResolver currentUserResolver;
    private final ListAvailableOrdersUseCase listAvailableOrdersUseCase;

    /**
     * "Mis pedidos": los pedidos del usuario autenticado según sus roles (Restaurante: los de su
     * restaurante; Cliente: los que hizo). La identidad sale siempre del JWT; el parámetro
     * {@code user_id}, si viene, debe coincidir con ella (403 si no) y no cambia el resultado.
     */
    @GetMapping
    public ApiResponse<List<OrderListResponse>> listOrders(
            @RequestParam(value = "user_id", required = false) Long userIdLong,
            @RequestParam(value = "view", required = false) String view,
            @RequestParam(value = "status", required = false) String statusFilter,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestHeader(value = "X-My-Store-Restaurant", required = false) Long restaurantIdLong) {
        UUID authenticatedUserId = currentUserResolver.requireCurrentUserId();
        Set<Role> authenticatedRoles = currentUserResolver.requireCurrentRoles();
        log.debug("GET /api/orders, user_id={}, view={}, restaurantHeader={}", userIdLong, view, restaurantIdLong);
        if (userIdLong != null && !authenticatedUserId.equals(IdConverter.toUuid(userIdLong))) {
            throw new AccessDeniedException("No puedes consultar pedidos de otro usuario");
        }
        Set<Role> roles = rolesForView(authenticatedRoles, view);
        OrderListQuery query = listQuery(statusFilter, page, size);
        UUID requestedRestaurantId = restaurantIdLong != null ? IdConverter.toUuid(restaurantIdLong) : null;
        List<Order> orders;
        if (query.hasStatusFilter() || query.isPaged()) {
            orders = listOrdersUseCase.page(authenticatedUserId, roles, requestedRestaurantId, query).orders();
        } else {
            orders = requestedRestaurantId != null
                    ? listOrdersUseCase.execute(authenticatedUserId, roles, requestedRestaurantId)
                    : listOrdersUseCase.execute(authenticatedUserId, roles);
        }
        List<OrderListResponse> response = orders.stream()
                .map(this::toListResponse)
                .collect(Collectors.toList());
        return ApiResponse.success(response);
    }

    /** Filtros de la lista: {@code status} separado por comas, {@code page} desde 0 y {@code size} de 1 a 100. */
    private static OrderListQuery listQuery(String statusFilter, Integer page, Integer size) {
        Set<OrderStatus> statuses = null;
        if (statusFilter != null && !statusFilter.isBlank()) {
            statuses = new LinkedHashSet<>();
            for (String raw : statusFilter.split(",")) {
                try {
                    statuses.add(OrderStatus.fromValue(raw.trim()));
                } catch (IllegalArgumentException e) {
                    throw new OrderDomainException("Estado de pedido invalido: " + raw.trim());
                }
            }
        }
        if (size != null && (size < 1 || size > OrderListQuery.MAX_SIZE)) {
            throw new OrderDomainException("El tamano de pagina debe estar entre 1 y " + OrderListQuery.MAX_SIZE);
        }
        if (page != null && (page < 0 || size == null)) {
            throw new OrderDomainException("La pagina debe ser 0 o mayor y se pide junto con size");
        }
        return new OrderListQuery(statuses, page, size);
    }

    private static Set<Role> rolesForView(Set<Role> authenticatedRoles, String view) {
        if (view == null || view.isBlank()) {
            return authenticatedRoles;
        }
        return switch (view.trim().toLowerCase()) {
            case "restaurant" -> requiredRole(authenticatedRoles, Role.RESTAURANTE);
            case "client" -> requiredRole(authenticatedRoles, Role.CLIENTE);
            default -> throw new OrderDomainException("Vista de pedidos invalida");
        };
    }

    private static Set<Role> requiredRole(Set<Role> authenticatedRoles, Role role) {
        if (!authenticatedRoles.contains(role)) {
            throw new AccessDeniedException("No tienes permiso para esta vista de pedidos");
        }
        return Set.of(role);
    }

    /**
     * PR-orders-available (spec FR-2): pedidos de un restaurante que el repartidor puede
     * tomar (LISTO_PARA_RETIRO, sin repartidor asignado, FIFO). Solo rol Repartidor (403).
     * Wire: {@code restaurant_id} Long (lo emite catalog-service); dominio: UUID — misma
     * conversión al límite que {@link #listOrders}.
     */
    @GetMapping("/available-for-delivery")
    public ApiResponse<List<AvailableDeliveryOrderResponse>> listAvailableForDelivery(
            @RequestParam("restaurant_id") Long restaurantIdLong,
            @RequestParam(value = "limit", defaultValue = "5") int limit) {
        log.debug("GET /api/orders/available-for-delivery, restaurant_id={}, limit={}", restaurantIdLong, limit);
        if (!currentUserResolver.hasRole(Role.REPARTIDOR)) {
            throw new AccessDeniedException("Solo los repartidores pueden ver pedidos disponibles");
        }
        List<Order> orders = listAvailableOrdersUseCase.execute(IdConverter.toUuid(restaurantIdLong), limit);
        return ApiResponse.success(orders.stream()
                .map(this::toAvailableDeliveryResponse)
                .collect(Collectors.toList()));
    }

    @GetMapping("/{id}")
    public ApiResponse<OrderDetailResponse> getOrderDetail(@PathVariable("id") String rawOrderId) {
        UUID orderId = resolveOrderId(rawOrderId);
        log.debug("GET /api/orders/{}", orderId);
        Order order = getOrderDetailUseCase.execute(orderId,
                currentUserResolver.requireCurrentRoles(), currentUserResolver.requireCurrentUserId());
        return ApiResponse.success(toDetailResponse(order));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CreatedOrderResult> createOrder(
            @Valid @RequestBody CreateOrderRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        log.debug("POST /api/orders");

        // Wire: Long (lo emite catalog-service para productId). Dominio interno: UUID.
        // Conversión al límite, mismo criterio que /api/internal/orders/claim y listOrders.
        // Si el client no envió productId en ninguno de los dos formatos, queda null y el
        // use case dispara OrderDomainException ("productId obligatorio") antes de tocar catalog.
        List<CreateOrderCommand.ItemRequest> cmdItems;
        if (request.getItems() != null && !request.getItems().isEmpty()) {
            cmdItems = request.getItems().stream()
                    .map(item -> CreateOrderCommand.ItemRequest.builder()
                            .productId(item.getProductId() != null ? IdConverter.toUuid(item.getProductId()) : null)
                            .quantity(item.getQuantity())
                            .build())
                    .collect(Collectors.toList());
        } else {
            cmdItems = List.of(CreateOrderCommand.ItemRequest.builder()
                    .productId(request.getProductId() != null ? IdConverter.toUuid(request.getProductId()) : null)
                    .quantity(request.getQuantity() != null ? request.getQuantity() : 1)
                    .build());
        }

        // GAP-04: el userId del pedido es SIEMPRE el del JWT autenticado, nunca el del
        // body — el campo request.getUserId() se ignora a propósito (ver clase Javadoc).
        UUID authenticatedUserId = currentUserResolver.requireCurrentUserId();

        CreateOrderCommand command = CreateOrderCommand.builder()
                .userId(authenticatedUserId)
                .clientProfileAllowed(currentUserResolver.hasRole(Role.CLIENTE))
                .address(request.getAddress())
                .commune(request.getCommune())
                .paymentMethod(request.getPaymentMethod())
                .receptionMode(ReceptionMode.fromRequest(request.getReceptionMode()))
                .idempotencyKey(idempotencyKey)
                .deliveryLatitude(request.getLatitude())
                .deliveryLongitude(request.getLongitude())
                .distanceKm(request.getDistanceKm())
                .estimatedMinutes(request.getEstimatedMinutes())
                .items(cmdItems)
                .build();

        CreatedOrderResult result = createOrderUseCase.execute(command);
        return ApiResponse.success("Pedido creado", result);
    }

    /**
     * PR-orders-status-authz (spec FR-4): el use case valida rol (403), ownership del
     * restaurante para el rol Restaurante (403) y la transición desde el estado actual (409),
     * con los roles e identidad tomados del JWT — nunca del body.
     */
    @PutMapping("/{id}/status")
    public ApiResponse<Void> updateOrderStatus(
            @PathVariable("id") String rawOrderId,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        UUID orderId = resolveOrderId(rawOrderId);
        log.debug("PUT /api/orders/{}/status, status={}", orderId, request.getStatus());
        Set<Role> currentRoles = currentUserResolver.requireCurrentRoles();
        UUID currentUserId = currentUserResolver.requireCurrentUserId();
        if (request.getReasonCode() == null) {
            updateOrderStatusUseCase.execute(orderId, request.getStatus(), currentRoles, currentUserId);
        } else {
            updateOrderStatusUseCase.execute(orderId, request.getStatus(), currentRoles, currentUserId,
                    request.getReasonCode(), request.getReasonText());
        }
        return ApiResponse.success("Estado actualizado");
    }

    /**
     * Confirma la entrega con el código que el cliente le dicta al repartidor. Es la única vía
     * hacia ENTREGADO. Código correcto: 200. Incorrecto: 422 con los intentos restantes (y
     * {@code codeRenewed} si el código se anuló y se emitió uno nuevo al cliente). Pedido
     * bloqueado por intentos agotados: 423.
     */
    @PostMapping("/{id}/deliver")
    public ResponseEntity<?> deliverOrder(
            @PathVariable("id") String rawOrderId,
            @Valid @RequestBody DeliverOrderRequest request) {
        UUID orderId = resolveOrderId(rawOrderId);
        log.debug("POST /api/orders/{}/deliver", orderId);
        DeliveryCodeVerification result = verifyDeliveryCodeUseCase.execute(
                orderId, request.getCode(),
                currentUserResolver.requireCurrentRoles(), currentUserResolver.requireCurrentUserId());
        return switch (result.outcome()) {
            case DELIVERED -> ResponseEntity.ok(ApiResponse.success("Pedido entregado"));
            case WRONG_CODE -> codeError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR",
                    "Codigo incorrecto. " + attemptsLeft(result.remainingAttempts()),
                    result.remainingAttempts(), false);
            case CODE_RENEWED -> codeError(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_ERROR",
                    "Codigo incorrecto. Se agotaron los intentos: se genero un codigo nuevo para el cliente. "
                            + attemptsLeft(result.remainingAttempts()),
                    result.remainingAttempts(), true);
            case LOCKED -> codeError(HttpStatus.LOCKED, "LOCKED",
                    "Entrega bloqueada por intentos agotados. El pedido fue cancelado: no se pudo verificar la identidad de quien recibe el pedido", 0, false);
        };
    }

    /** La app solo muestra el texto del message, así que los intentos restantes van dentro de él. */
    private static String attemptsLeft(int remaining) {
        return remaining == 1 ? "Queda 1 intento." : "Quedan " + remaining + " intentos.";
    }

    private static ResponseEntity<DeliveryCodeErrorResponse> codeError(
            HttpStatus status, String error, String message, int remainingAttempts, boolean codeRenewed) {
        return ResponseEntity.status(status).body(DeliveryCodeErrorResponse.builder()
                .status(status.value())
                .error(error)
                .message(message)
                .remainingAttempts(remainingAttempts)
                .codeRenewed(codeRenewed)
                .build());
    }

    /**
     * Public clients use the numeric order id emitted by Delivery and Catalog.
     * UUID remains accepted for backwards compatibility with older clients.
     *
     * <p>Delegates to {@link OrderIdResolver} so the rule has a single source: the
     * same criterion applies to every endpoint that takes an order id in the path.</p>
     */
    private static String cancelMessage(Order order) {
        CancellationReason reason = CancellationReason.fromCode(order.getCancelReason());
        if (reason == null) {
            return null;
        }
        // En "Otro motivo" lo que informa es el texto que escribio la tienda.
        String text = order.getCancelReasonText();
        if (reason == CancellationReason.OTRO && text != null) {
            return text;
        }
        if (reason == CancellationReason.ANULADO_TRAS_RETIRO && text != null && !text.isBlank()) {
            return reason.getMessage() + ": " + text;
        }
        return reason.getMessage();
    }

    private static UUID resolveOrderId(String rawOrderId) {
        return OrderIdResolver.resolve(rawOrderId);
    }

    // =========================================================================
    // Mappers
    // =========================================================================

    private OrderListResponse toListResponse(Order order) {
        String clientName = order.getClientInfo() != null ? order.getClientInfo().fullName() : "";
        String clientPhone = order.getClientInfo() != null ? order.getClientInfo().getPhone() : "";
        String clientEmail = order.getClientInfo() != null ? order.getClientInfo().getEmail() : "";
        String restaurantName = order.getRestaurantInfo() != null ? order.getRestaurantInfo().getName() : "";

        return OrderListResponse.builder()
                .id(order.getId())
                .code(order.code())
                .status(order.getStatus().getValue())
                .address(order.getAddress())
                .commune(order.getCommune())
                .cancelReason(order.getCancelReason())
                .cancelReasonMessage(cancelMessage(order))
                .cancelledAt(order.getCancelledAt())
                .subtotal(order.getSubtotal())
                .deliveryFee(order.getDeliveryFee())
                .total(order.getTotal())
                .paymentMethod(order.getPaymentMethod().getValue())
                .clientName(clientName)
                .clientPhone(clientPhone)
                .clientEmail(clientEmail)
                .restaurantName(restaurantName)
                .deliveryId(order.getDeliveryId())
                .receptionMode(order.getReceptionMode().name())
                .createdAt(order.getCreatedAt())
                .build();
    }

    private AvailableDeliveryOrderResponse toAvailableDeliveryResponse(Order order) {
        String restaurantName = order.getRestaurantInfo() != null
                ? order.getRestaurantInfo().getName()
                : "Restaurante " + IdConverter.toLong(order.getRestaurantId());
        String restaurantAddress = order.getRestaurantInfo() != null
                ? order.getRestaurantInfo().getAddress()
                : "";
        String pickupAddress = restaurantAddress == null || restaurantAddress.isBlank()
                ? restaurantName
                : restaurantName + ", " + restaurantAddress;
        String clientName = order.getClientInfo() != null ? order.getClientInfo().fullName() : "";

        return new AvailableDeliveryOrderResponse(
                IdConverter.toLong(order.getId()),
                IdConverter.toLong(order.getRestaurantId()),
                order.code(),
                order.getStatus().getValue(),
                restaurantName,
                pickupAddress,
                order.getAddress(),
                order.getCommune(),
                clientName,
                order.getTotal(),
                order.getRoute() != null && order.getRoute().getDistanceKm() != null
                        ? order.getRoute().getDistanceKm().doubleValue()
                        : null,
                order.getRoute() != null ? order.getRoute().getEstimatedMinutes() : null,
                order.getReceptionMode().name(),
                order.getRestaurantInfo() != null ? order.getRestaurantInfo().getLatitude() : null,
                order.getRestaurantInfo() != null ? order.getRestaurantInfo().getLongitude() : null);
    }

    private OrderDetailResponse toDetailResponse(Order order) {
        OrderDetailResponse.ClientDto client = null;
        if (order.getClientInfo() != null) {
            client = OrderDetailResponse.ClientDto.builder()
                    .name(order.getClientInfo().fullName())
                    .email(order.getClientInfo().getEmail())
                    .phone(order.getClientInfo().getPhone())
                    .build();
        }

        OrderDetailResponse.RestaurantDto restaurant = null;
        if (order.getRestaurantInfo() != null) {
            restaurant = OrderDetailResponse.RestaurantDto.builder()
                    .name(order.getRestaurantInfo().getName())
                    .address(order.getRestaurantInfo().getAddress())
                    .build();
        }

        OrderDetailResponse.DeliveryDto delivery = null;
        if (order.getDeliveryInfo() != null) {
            delivery = OrderDetailResponse.DeliveryDto.builder()
                    .name(order.getDeliveryInfo().fullName())
                    .phone(order.getDeliveryInfo().getPhone())
                    .vehicle(order.getDeliveryInfo().getVehicle())
                    .build();
        }

        OrderDetailResponse.RouteDto route = null;
        if (order.getRoute() != null) {
            route = OrderDetailResponse.RouteDto.builder()
                    .id(order.getRoute().getRouteId())
                    .pickupAddress(order.getRoute().getPickupAddress())
                    .deliveryAddress(order.getRoute().getDeliveryAddress())
                    .distanceKm(order.getRoute().getDistanceKm())
                    .estimatedMinutes(order.getRoute().getEstimatedMinutes())
                    .status(order.getRoute().getStatus())
                    .build();
        }

        List<OrderDetailResponse.ItemDto> items = order.getItems().stream().map(item ->
                OrderDetailResponse.ItemDto.builder()
                        .id(item.getId())
                        .name(item.getProductName())
                        .description(item.getProductDescription())
                        .image(item.getProductImage())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .total(item.getLineTotal())
                        .build()
        ).collect(Collectors.toList());

        return OrderDetailResponse.builder()
                .id(order.getId())
                .code(order.code())
                .status(order.getStatus().getValue())
                .address(order.getAddress())
                .commune(order.getCommune())
                .cancelReason(order.getCancelReason())
                .cancelReasonMessage(cancelMessage(order))
                .cancelledAt(order.getCancelledAt())
                .subtotal(order.getSubtotal())
                .deliveryFee(order.getDeliveryFee())
                .total(order.getTotal())
                .paymentMethod(order.getPaymentMethod().getValue())
                .createdAt(order.getCreatedAt())
                .receptionMode(order.getReceptionMode().name())
                .deliveryCode(order.getDeliveryCode())
                .client(client)
                .restaurant(restaurant)
                .delivery(delivery)
                .route(route)
                .items(items)
                .build();
    }
}
