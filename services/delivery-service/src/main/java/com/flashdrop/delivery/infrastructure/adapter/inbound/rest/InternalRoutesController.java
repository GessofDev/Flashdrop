package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.dto.ApiResponse;
import com.flashdrop.delivery.application.dto.CreateDeliveryRouteRequest;
import com.flashdrop.delivery.application.dto.InternalUpdateRouteStatusRequest;
import com.flashdrop.delivery.application.dto.ReleaseDeliveryRouteRequest;
import com.flashdrop.delivery.application.dto.RouteResponse;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.domain.model.DeliveryRoute;
import com.flashdrop.delivery.domain.valueobjects.Distance;
import com.flashdrop.delivery.domain.valueobjects.EstimatedTime;
import com.flashdrop.delivery.domain.valueobjects.RouteStatus;

import java.math.BigDecimal;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/routes")
public class InternalRoutesController {

    private static final Logger log = LoggerFactory.getLogger(InternalRoutesController.class);

    private final RouteRepository routeRepository;

    public InternalRoutesController(RouteRepository routeRepository) {
        this.routeRepository = routeRepository;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RouteResponse>> createRoute(
            @Valid @RequestBody CreateDeliveryRouteRequest request) {
        log.info("POST /api/internal/routes - Creating route for orderId={}", request.orderId());

        DeliveryRoute route = new DeliveryRoute(
                null,
                request.orderId(),
                request.pickupAddress(),
                request.deliveryAddress(),
                Distance.of(request.distanceKm() != null
                        ? BigDecimal.valueOf(request.distanceKm())
                        : null),
                EstimatedTime.of(request.estimatedMinutes()),
                RouteStatus.fromAnyValue(request.status()),
                null
        );

        route.setReceptionMode(request.receptionMode());
        route.setCommune(request.commune());
        route.setPickupCoordinates(request.pickupLatitude(), request.pickupLongitude());
        route.setClientUserId(request.clientUserId());
        route.setMerchantId(request.merchantId());

        DeliveryRoute saved = routeRepository.save(route);
        return new ResponseEntity<>(
                ApiResponse.success(toResponse(saved)),
                HttpStatus.CREATED);
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<ApiResponse<RouteResponse>> getByOrderId(@PathVariable Long orderId) {
        log.info("GET /api/internal/routes/order/{}", orderId);

        return routeRepository.findByOrderId(orderId)
                .map(this::toResponse)
                .map(response -> ResponseEntity.ok(ApiResponse.success(response)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{routeId}/status")
    public ResponseEntity<ApiResponse<RouteResponse>> updateStatus(
            @PathVariable Long routeId,
            @Valid @RequestBody InternalUpdateRouteStatusRequest request) {
        log.info("PATCH /api/internal/routes/{}/status - Updating status to: {}", routeId, request.status());

        DeliveryRoute updated = updateStatusInternal(routeId, RouteStatus.fromAnyValue(request.status()));
        return ResponseEntity.ok(ApiResponse.success(toResponse(updated)));
    }

    /**
     * Updates a route's status by {@code orderId} (the only identifier orders-service
     * has when claiming an order). Resolves the underlying route via
     * {@link RouteRepository#findByOrderId(Long)} and delegates the actual status
     * transition to {@link RouteRepository#updateStatus(Long, String)}.
     *
     * <p>Returns 400 (via the {@link #handleIllegalArgument} handler) when no route
     * is found for the given {@code orderId}, except for a cancellation: closing a
     * route that does not exist leaves nothing to do, so it answers 200 without data
     * and Orders can still reject the order.
     */
    @PatchMapping("/order/{orderId}/status")
    public ResponseEntity<ApiResponse<RouteResponse>> updateStatusByOrderId(
            @PathVariable Long orderId,
            @Valid @RequestBody InternalUpdateRouteStatusRequest request) {
        log.info("PATCH /api/internal/routes/order/{}/status - Updating status to: {}", orderId, request.status());

        RouteStatus targetStatus = RouteStatus.fromAnyValue(request.status());
        var route = routeRepository.findByOrderId(orderId);
        if (route.isEmpty() && targetStatus.isCancellation()) {
            log.warn("No hay ruta para el pedido {}: no queda nada que cerrar", orderId);
            return ResponseEntity.ok(ApiResponse.success((RouteResponse) null));
        }
        DeliveryRoute updated = updateStatusInternal(route
                .orElseThrow(() -> new IllegalArgumentException("No route found for orderId=" + orderId))
                .getId(), targetStatus);
        return ResponseEntity.ok(ApiResponse.success(toResponse(updated)));
    }

    /**
     * Releases a route from the courier that currently owns it. The expected
     * courier id prevents a stale caller from releasing a route that has
     * already changed hands.
     */
    @PostMapping("/order/{orderId}/release")
    public ResponseEntity<ApiResponse<RouteResponse>> releaseByOrderId(
            @PathVariable Long orderId,
            @Valid @RequestBody ReleaseDeliveryRouteRequest request) {
        log.info("POST /api/internal/routes/order/{}/release - Releasing expected delivery person: {}",
                orderId, request.expectedDeliveryId());

        DeliveryRoute released = routeRepository.releaseDeliveryPerson(
                orderId, request.expectedDeliveryId());
        return ResponseEntity.ok(ApiResponse.success(toResponse(released)));
    }

    /**
     * Existing status transitions keep their previous behavior. Cancellation
     * states use the locked close operation so retries are idempotent and a
     * terminal route cannot be overwritten.
     */
    private DeliveryRoute updateStatusInternal(Long routeId, RouteStatus targetStatus) {
        if (targetStatus.isCancellation()) {
            return routeRepository.closeRoute(routeId, targetStatus);
        }
        return routeRepository.updateStatus(routeId, targetStatus.getDbValue());
    }

    private RouteResponse toResponse(DeliveryRoute route) {
        return new RouteResponse(
                route.getId(),
                route.getOrderId(),
                route.getPickupAddress(),
                route.getDeliveryAddress(),
                route.getDistanceKm() != null ? route.getDistanceKm().getValue().doubleValue() : null,
                route.getEstimatedMinutes() != null ? route.getEstimatedMinutes().getMinutes() : null,
                route.getStatus() != null ? route.getStatus().getDbValue() : null,
                route.getCreatedAt(),
                null,
                route.getReceptionMode(),
                route.isDeliveryPinRequired(),
                route.getCommune(),
                route.getPickupLatitude(),
                route.getPickupLongitude(),
                route.getMerchantId()
        );
    }

    /**
     * Handles illegal-argument payloads coming from the use case (e.g. a route id
     * that does not exist). Returns a clean 400 with the original message.
     */
    @org.springframework.web.bind.annotation.ExceptionHandler(java.lang.IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Object>> handleIllegalArgument(java.lang.IllegalArgumentException ex) {
        log.warn("Bad request payload: {}", ex.getMessage());
        return ResponseEntity.badRequest()
                .body(ApiResponse.error(ex.getMessage()));
    }
}
