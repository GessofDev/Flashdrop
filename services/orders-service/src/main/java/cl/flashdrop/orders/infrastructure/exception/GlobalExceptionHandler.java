package cl.flashdrop.orders.infrastructure.exception;

import cl.flashdrop.orders.domain.exception.AccountDeletionBlockedException;
import cl.flashdrop.orders.domain.exception.CourierBlockedException;
import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.exception.ForbiddenOperationException;
import cl.flashdrop.orders.domain.exception.SupportConflictException;
import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.infrastructure.api.dto.response.TicketConflictResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.ErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Manejador global de excepciones para orders-service.
 *
 * <p>Retorna la estructura {@code { "status": int, "error": "CONSTANTE", "message": "..." } }
 * definida en {@code MIGRATION_PLAN.md} §10 ("Códigos de error estándar"). El código {@code error}
 * usa las constantes de esa tabla (BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, CONFLICT,
 * VALIDATION_ERROR, INTERNAL_ERROR, SERVICE_UNAVAILABLE), no la frase de razón HTTP.</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(OrderDomainException.class)
    public ResponseEntity<ErrorResponse> handleDomainException(OrderDomainException ex) {
        log.warn("Excepción de dominio de pedido capturada: {}", ex.getMessage());
        String msg = ex.getMessage();
        // Mapeo dinámico de estados HTTP para coincidir con las reglas de negocio existentes.
        // Comparación case-insensitive: los mensajes de dominio no siguen una convención de
        // capitalización fija (ej. "Ya tienes..." vs. "ya fueron tomados...").
        // Sin tildes: los mensajes públicos llevan tildes ("están", "tomó") y el mapeo no debe
        // depender de ellas.
        String lowerMsg = withoutAccents(msg).toLowerCase(Locale.ROOT);
        HttpStatus status = HttpStatus.BAD_REQUEST;
        if (lowerMsg.contains("no encontrado") || lowerMsg.contains("no existen")
                || lowerMsg.contains("no disponibles") || lowerMsg.contains("no estan disponibles")
                || lowerMsg.startsWith("ya no esta disponible")) {
            status = HttpStatus.NOT_FOUND;
        } else if (lowerMsg.contains("perfil de repartidor")) {
            status = HttpStatus.FORBIDDEN;
        } else if (lowerMsg.contains("ya tienes") || lowerMsg.contains("ya fueron tomados") || lowerMsg.contains("alguien tomo")
                || lowerMsg.contains("transicion de estado no permitida")) {
            status = HttpStatus.CONFLICT;
        }

        return build(status, publicMessage(msg));
    }

    private static String withoutAccents(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static final String STATE_CONFLICT_PREFIX = "Transicion de estado no permitida";

    /**
     * El texto interno de un conflicto de estado ("... Preparando -> Preparando") sirve para el log y para decidir el
     * 409, pero no para quien usa la app: aqui se traduce, sin cambiar el codigo HTTP.
     */
    private static String publicMessage(String message) {
        if (!message.startsWith(STATE_CONFLICT_PREFIX)) {
            return message;
        }
        if (message.contains("asignado a un repartidor")) {
            return "Este pedido ya tiene un repartidor asignado. Contacta a soporte.";
        }
        if (message.contains("codigo de verificacion")) {
            return "La entrega se confirma con el c\u00f3digo de verificaci\u00f3n del cliente.";
        }
        if (message.contains("Preparando -> Cancelado") || message.contains("Listo para retiro -> Cancelado")) {
            return "Tu pedido ya est\u00e1 en preparaci\u00f3n, contacta a la tienda.";
        }
        return "Este pedido ya fue actualizado. Revisa su estado.";
    }

    /**
     * Operación no autorizada por rol u ownership (p.ej. cambio de estado no permitido para
     * el rol — PR-orders-status-authz —, o consultar las ventas de otro restaurante —
     * PR-orders-metrics). Handler dedicado en vez del matching por texto de
     * {@link #handleDomainException}.
     */
    @ExceptionHandler(ForbiddenOperationException.class)
    public ResponseEntity<ErrorResponse> handleForbiddenOperation(ForbiddenOperationException ex) {
        log.warn("Operacion no autorizada: {}", ex.getMessage());
        return build(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    /** Eliminacion de cuenta bloqueada por pedidos en curso (F5). */
    // ------------------------------------------------------------------ soporte

    @ExceptionHandler(TicketValidationException.class)
    public ResponseEntity<ErrorResponse> handleTicketValidation(TicketValidationException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(TicketNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleTicketNotFound(TicketNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(TicketRateLimitException.class)
    public ResponseEntity<ErrorResponse> handleTicketRateLimit(TicketRateLimitException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ErrorResponse.builder()
                .status(HttpStatus.TOO_MANY_REQUESTS.value()).error("TOO_MANY_REQUESTS").message(ex.getMessage()).build());
    }

    @ExceptionHandler(SupportConflictException.class)
    public ResponseEntity<ErrorResponse> handleSupportConflict(SupportConflictException ex) {
        log.warn("Accion de soporte en conflicto: {}", ex.getMessage());
        return build(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(TicketConflictException.class)
    public ResponseEntity<TicketConflictResponse> handleTicketConflict(TicketConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new TicketConflictResponse(
                HttpStatus.CONFLICT.value(), "CONFLICT", ex.getMessage(), ex.getExistingTicketId()));
    }

    /** Repartidor bloqueado por soporte. La app lo reconoce por el codigo en {@code error}, no por el mensaje. */
    @ExceptionHandler(CourierBlockedException.class)
    public ResponseEntity<ErrorResponse> handleCourierBlocked(CourierBlockedException ex) {
        log.warn("Repartidor bloqueado: no puede tomar pedidos");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ErrorResponse.builder()
                .status(HttpStatus.FORBIDDEN.value()).error(CourierBlockedException.CODE).message(ex.getMessage()).build());
    }

    @ExceptionHandler(AccountDeletionBlockedException.class)
    public ResponseEntity<ErrorResponse> handleAccountDeletionBlocked(AccountDeletionBlockedException ex) {
        log.warn("Eliminacion de cuenta bloqueada: {}", ex.getMessage());
        return build(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        log.warn("Error de validación de argumentos REST: {}", details);
        return build(HttpStatus.BAD_REQUEST, details);
    }

    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<ErrorResponse> handleExternalService(ExternalServiceException ex) {
        log.warn("Fallo en servicio interno externo: {}", ex.getMessage());
        // Si el otro servicio respondio con error, su cuerpo es interno: queda en el log, no en la respuesta.
        String message = ex.getCause() instanceof HttpStatusCodeException
                ? "No se pudo completar la operaci\u00f3n. Intenta nuevamente."
                : ex.getMessage();
        return build(ex.getStatus(), message);
    }

    /**
     * GAP-03/GAP-04 (auditoría 2026-09-04): {@link cl.flashdrop.orders.infrastructure.api.CurrentUserResolver}
     * y los controllers lanzan esta excepción de Spring Security cuando el usuario autenticado intenta operar
     * con una identidad que no es la suya (ej. userId ajeno en {@code POST /api/orders} o
     * {@code GET /api/orders?user_id=}). Se mapea a 403/FORBIDDEN, no al 500 genérico que
     * produciría el handler de {@code Exception.class} si esta excepción no se declarara aquí.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        log.warn("Acceso denegado: {}", ex.getMessage());
        return build(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    /**
     * Payload malformado (JSON inválido, tipo de campo que no matchea — p.ej. UUID donde
     * se esperaba Long, número malformado, etc.). Antes este caso caía al {@code
     * handleGenericException(Exception)} de abajo y se devolvía 500/INTERNAL_ERROR con el
     * mensaje crudo de Jackson — incorrecto: es 400/BAD_REQUEST. Reportado en QA Floci
     * 2026-09-10 cuando el bug del wire shape (UUID vs Long) causaba "Cannot deserialize
     * value of type java.util.UUID from String '1'" como 500 al frontend.
     *
     * <p>Se devuelve un mensaje genérico para no filtrar detalles internos de Jackson
     * (mantiene el principio S-11 de no exponer rutas internas) pero útil para que el
     * cliente sepa que el body está mal.</p>
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex) {
        log.warn("Payload de request malformado: {}", ex.getMostSpecificCause().getMessage());
        return build(HttpStatus.BAD_REQUEST, "Cuerpo del request invalido o malformado");
    }

    /**
     * Parametro de query/path no convertible al tipo esperado (p.ej. {@code ?user_id=abc}
     * cuando se esperaba Long). Misma familia que {@link #handleNotReadable}: error del
     * cliente, no del servidor. Sin este handler caería al 500/INTERNAL_ERROR con el
     * stacktrace de Spring al cliente. Detectado en CI 2026-09-10 junto al fix de wire
     * shape: los 3 tests de {@code SecurityIntegrationTest} que mandaban UUID strings
     * para {@code user_id} reventaban con {@code MethodArgumentTypeMismatchException}.
     *
     * <p>El mensaje expone sólo el nombre del parámetro (no el valor crudo) para no
     * filtrar input del usuario que pudiera contener credenciales u otra info sensible.</p>
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Parametro '{}' no convertible a {}: {}", ex.getName(),
                ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "?",
                ex.getValue());
        return build(HttpStatus.BAD_REQUEST,
                "Parametro invalido: " + ex.getName());
    }

    /**
     * Parámetro de query obligatorio ausente (p.ej. {@code restaurant_id} en
     * {@code GET /api/orders/available-for-delivery}). Sin este handler caía al
     * 500/INTERNAL_ERROR genérico — es un error del cliente: 400/BAD_REQUEST.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        log.warn("Parametro obligatorio ausente: {}", ex.getParameterName());
        return build(HttpStatus.BAD_REQUEST, "Parametro obligatorio: " + ex.getParameterName());
    }

    /** Ruta que no existe: es un 404 del cliente, no un fallo del servidor. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex) {
        log.warn("Recurso inexistente: {}", ex.getResourcePath());
        return build(HttpStatus.NOT_FOUND, "Recurso no encontrado");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        log.error("Error no controlado capturado: ", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno del servidor");
    }

    private static ResponseEntity<ErrorResponse> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(
                ErrorResponse.builder()
                        .status(status.value())
                        .error(errorCodeFor(status))
                        .message(message)
                        .build()
        );
    }

    /**
     * Traduce un {@link HttpStatus} a la constante de {@code error} de MIGRATION_PLAN.md §10.
     * Códigos fuera de la tabla (ej. 502 de un upstream caído) caen al bucket más cercano.
     */
    private static String errorCodeFor(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> "BAD_REQUEST";
            case UNAUTHORIZED -> "UNAUTHORIZED";
            case FORBIDDEN -> "FORBIDDEN";
            case NOT_FOUND -> "NOT_FOUND";
            case CONFLICT -> "CONFLICT";
            case UNPROCESSABLE_ENTITY -> "VALIDATION_ERROR";
            case SERVICE_UNAVAILABLE, BAD_GATEWAY, GATEWAY_TIMEOUT -> "SERVICE_UNAVAILABLE";
            default -> status.is5xxServerError() ? "INTERNAL_ERROR" : "BAD_REQUEST";
        };
    }
}
