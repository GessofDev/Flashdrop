package com.flashdrop.delivery.infrastructure.exception;

import com.flashdrop.delivery.domain.exception.CourierBlockedException;
import com.flashdrop.delivery.domain.exception.CourierLocationNotFoundException;
import com.flashdrop.delivery.domain.exception.CourierRoleMissingException;
import com.flashdrop.delivery.domain.exception.DeliveryUserNotFoundException;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonActiveRouteConflictException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonAlreadyExistsException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonStateConflictException;
import com.flashdrop.delivery.domain.exception.NoActiveRouteException;
import com.flashdrop.delivery.domain.exception.OrderClaimFailedException;
import com.flashdrop.delivery.domain.exception.OrderReleaseFailedException;
import com.flashdrop.delivery.domain.exception.RouteAlreadyAssignedException;
import com.flashdrop.delivery.domain.exception.RouteNotFoundException;
import com.flashdrop.delivery.domain.exception.RouteNotPrecreatedException;
import com.flashdrop.delivery.domain.exception.RouteReleaseConflictException;
import com.flashdrop.delivery.domain.exception.RouteAccessDeniedException;
import com.flashdrop.delivery.domain.exception.RouteDeliveryRequiresCodeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(CourierBlockedException.class)
    public ResponseEntity<Map<String, Object>> handleCourierBlocked(CourierBlockedException ex) {
        log.warn("Blocked courier attempted action: {}", ex.getMessage());
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.FORBIDDEN.value());
        body.put("error", CourierBlockedException.ERROR_CODE);
        body.put("code", CourierBlockedException.ERROR_CODE);
        body.put("message", ex.getMessage());
        return new ResponseEntity<>(body, HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(OrderReleaseFailedException.class)
    public ResponseEntity<Map<String, Object>> handleOrderReleaseFailed(OrderReleaseFailedException ex) {
        HttpStatus status = ex.getStatus() != null ? ex.getStatus() : HttpStatus.SERVICE_UNAVAILABLE;
        log.warn("Order release delegation failed (status={}): {}", status, ex.getMessage());
        return buildErrorResponse(status, ex.getMessage());
    }

    @ExceptionHandler(RouteAccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleRouteAccessDenied(RouteAccessDeniedException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(RouteDeliveryRequiresCodeException.class)
    public ResponseEntity<Map<String, Object>> handleRouteDeliveryRequiresCode(
            RouteDeliveryRequiresCodeException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(DeliveryPersonNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleDeliveryPersonNotFound(
            DeliveryPersonNotFoundException ex) {
        log.error("Delivery person not found: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /**
     * WU-4: courier self-signup attempt with a userId that already has a
     * profile. The use case is intentionally not idempotent: we want the
     * client to know the signup is a no-op, not silently overwrite the
     * existing row.
     */
    @ExceptionHandler(DeliveryPersonAlreadyExistsException.class)
    public ResponseEntity<Map<String, Object>> handleDeliveryPersonAlreadyExists(
            DeliveryPersonAlreadyExistsException ex) {
        log.error("Delivery person already exists: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(DeliveryUserNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleDeliveryUserNotFound(DeliveryUserNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(CourierRoleMissingException.class)
    public ResponseEntity<Map<String, Object>> handleCourierRoleMissing(CourierRoleMissingException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(UserDirectoryUnavailableException.class)
    public ResponseEntity<Map<String, Object>> handleUserDirectoryUnavailable(UserDirectoryUnavailableException ex) {
        return buildErrorResponse(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(RouteNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleRouteNotFound(RouteNotFoundException ex) {
        log.error("Route not found: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(CourierLocationNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleCourierLocationNotFound(CourierLocationNotFoundException ex) {
        log.debug("Courier location not found: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(NoActiveRouteException.class)
    public ResponseEntity<Map<String, Object>> handleNoActiveRoute(NoActiveRouteException ex) {
        log.warn("Courier has no active route: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * Spring 6.1+ throws this for any path the DispatcherServlet cannot route
     * to a controller (e.g. typos, unmapped sub-paths, missing static resources).
     * Without this handler the catch-all {@link #handleGenericException(Exception)}
     * would map it to 500, which is misleading — the request simply targets a
     * non-existent resource.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoResourceFound(NoResourceFoundException ex) {
        String message = "No handler found for "
                + (ex.getHttpMethod() != null ? ex.getHttpMethod() : "?") + " "
                + (ex.getResourcePath() != null ? ex.getResourcePath() : ex.getMessage());
        log.warn("No resource found: {}", message);
        return buildErrorResponse(HttpStatus.NOT_FOUND, message);
    }

    @ExceptionHandler(RouteAlreadyAssignedException.class)
    public ResponseEntity<Map<String, Object>> handleRouteAlreadyAssigned(
            RouteAlreadyAssignedException ex) {
        log.error("Route already assigned: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(RouteReleaseConflictException.class)
    public ResponseEntity<Map<String, Object>> handleRouteReleaseConflict(
            RouteReleaseConflictException ex) {
        log.warn("Route release conflict: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(DeliveryPersonStateConflictException.class)
    public ResponseEntity<Map<String, Object>> handleDeliveryPersonStateConflict(
            DeliveryPersonStateConflictException ex) {
        log.warn("Delivery person state conflict: {}", ex.getMessage());
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.CONFLICT.value());
        body.put("error", HttpStatus.CONFLICT.getReasonPhrase());
        body.put("message", ex.getMessage());
        if (ex.getCurrentState() != null) {
            body.put("currentState", ex.getCurrentState());
        }
        return new ResponseEntity<>(body, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(DeliveryPersonActiveRouteConflictException.class)
    public ResponseEntity<Map<String, Object>> handleDeliveryPersonActiveRouteConflict(
            DeliveryPersonActiveRouteConflictException ex) {
        log.warn("Delivery person active route conflict: {}", ex.getMessage());
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.CONFLICT.value());
        body.put("error", HttpStatus.CONFLICT.getReasonPhrase());
        body.put("message", ex.getMessage());
        body.put("orderId", ex.getOrderId());
        return new ResponseEntity<>(body, HttpStatus.CONFLICT);
    }

    /**
     * Plan §9.5 D8: claim rejected because Orders has not yet published the
     * route for the given orderId. Same status code as "already claimed" (409)
     * but the message distinguishes the cause for the caller.
     */
    @ExceptionHandler(RouteNotPrecreatedException.class)
    public ResponseEntity<Map<String, Object>> handleRouteNotPrecreated(
            RouteNotPrecreatedException ex) {
        log.error("Route not pre-created: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * PR-B: orders-service claim delegation failed. Maps the upstream status
     * (carried by the exception) to the response. Routes may already be saved
     * (orphan) — the caller decides whether to reconcile.
     */
    @ExceptionHandler(OrderClaimFailedException.class)
    public ResponseEntity<Map<String, Object>> handleOrderClaimFailed(
            OrderClaimFailedException ex) {
        HttpStatus status = ex.getStatus() != null ? ex.getStatus() : HttpStatus.BAD_GATEWAY;
        log.error("Order claim delegation failed (upstreamStatus={}): {}",
                status, ex.getMessage(), ex);
        return buildErrorResponse(status, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        log.warn("Validation failed: {}", message);
        return buildErrorResponse(HttpStatus.BAD_REQUEST, message);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParam(MissingServletRequestParameterException ex) {
        log.warn("Missing required parameter: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        log.error("Invalid argument: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * Defence-in-depth: when a controller calls
     * {@code CurrentUserResolver.requireCurrentUserId()} and there is no
     * authentication in the SecurityContext, the resolver throws
     * {@link AccessDeniedException}. Spring Security would normally map
     * this to 401, but with {@code addFilters = false} (test slice) or in
     * a future configuration change, the security filter chain may not
     * run. This handler ensures the contract is uniform: no auth → 401.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(Exception ex) {
        log.error("Unexpected error: ", ex);
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }

    private String formatFieldError(FieldError fe) {
        return fe.getField() + ": " + (fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalid");
    }

    private ResponseEntity<Map<String, Object>> buildErrorResponse(HttpStatus status, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        return new ResponseEntity<>(body, status);
    }
}
