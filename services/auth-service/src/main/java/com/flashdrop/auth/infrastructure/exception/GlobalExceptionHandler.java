package com.flashdrop.auth.infrastructure.exception;

import com.flashdrop.auth.domain.exception.*;
import com.flashdrop.auth.infrastructure.adapter.inbound.rest.dto.ErrorResponse;
import com.flashdrop.observability.error.ApiError;
import com.flashdrop.observability.tracing.TraceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Traduce excepciones a la respuesta { code, service, trace_id, message }.
 * Nunca filtra stack traces ni mensajes internos (S-11, E-07).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String SERVICE = "auth-service";

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> handleInvalidCredentials(InvalidCredentialsException ex) {
        return build(HttpStatus.UNAUTHORIZED, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ApiError> handleInvalidToken(InvalidTokenException ex) {
        return build(HttpStatus.UNAUTHORIZED, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(InvalidResetTokenException.class)
    public ResponseEntity<ApiError> handleInvalidResetToken(InvalidResetTokenException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(InvalidEmailChangeTokenException.class)
    public ResponseEntity<ApiError> handleInvalidEmailChangeToken(InvalidEmailChangeTokenException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    public ResponseEntity<ApiError> handleEmailTaken(EmailAlreadyRegisteredException ex) {
        return build(HttpStatus.CONFLICT, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ResponseEntity<ApiError> handleEmailInUse(EmailAlreadyInUseException ex) {
        return build(HttpStatus.CONFLICT, ex.code(), ex.getMessage());
    }

    /**
     * Choque contra una restriccion unica de la base. El caso conocido es el
     * telefono repetido, en el alta o al editar el perfil: `users.phone` es
     * unico y ninguno de los dos lo comprueba antes de escribir, asi que
     * llegaba como 500. La seccion 10 del plan reserva el 409 para "recurso ya
     * existe".
     *
     * <p>El mensaje es deliberadamente generico: decir que campo choco
     * permitiria enumerar telefonos o correos registrados.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleConflictoDeDatos(DataIntegrityViolationException ex) {
        log.warn("Violacion de restriccion unica: {}", ex.getMostSpecificCause().getMessage());
        return build(HttpStatus.CONFLICT, "RESOURCE_ALREADY_EXISTS",
                "Ya existe un registro con esos datos");
    }

    @ExceptionHandler({AccountDeletionBlockedException.class, AccountDeletionInProgressException.class})
    public ResponseEntity<ApiError> handleAccountDeletionConflict(DomainException ex) {
        return build(HttpStatus.CONFLICT, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(AccountErasureUnavailableException.class)
    public ResponseEntity<ApiError> handleErasureUnavailable(AccountErasureUnavailableException ex) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, ex.code(), ex.getMessage());
    }

    // --- Foto de perfil (F10) ---

    @ExceptionHandler(InvalidProfilePhotoException.class)
    public ResponseEntity<ApiError> handleInvalidPhoto(InvalidProfilePhotoException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(ProfilePhotoTooLargeException.class)
    public ResponseEntity<ApiError> handlePhotoTooLarge(ProfilePhotoTooLargeException ex) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, ex.code(), ex.getMessage());
    }

    /** El archivo supera spring.servlet.multipart.max-file-size antes de llegar al controlador. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "AUTH_PHOTO_TOO_LARGE", "La foto supera el límite de 2 MB");
    }

    /** Falta el campo {@code file} o el cuerpo no es multipart valido: error del llamador, no 500. */
    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<ApiError> handleBadMultipart(Exception ex) {
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Falta la foto en el campo 'file'");
    }

    @ExceptionHandler(ProfilePhotoNotFoundException.class)
    public ResponseEntity<ApiError> handlePhotoNotFound(ProfilePhotoNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(PhotoStorageUnavailableException.class)
    public ResponseEntity<ApiError> handlePhotoStorageUnavailable(PhotoStorageUnavailableException ex) {
        log.warn("Almacenamiento de fotos no disponible: {}",
                ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage());
        return build(HttpStatus.SERVICE_UNAVAILABLE, ex.code(), "El almacenamiento de fotos no está disponible");
    }

    /** Login de una cuenta suspendida por soporte (solo con la contraseña correcta). La app lee el código. */
    @ExceptionHandler(AccountSuspendedException.class)
    public ResponseEntity<ApiError> handleAccountSuspended(AccountSuspendedException ex) {
        return build(HttpStatus.FORBIDDEN, ex.code(), ex.getMessage());
    }

    /** Suspender una cuenta ya suspendida o reactivar una que no lo está: solo ocurre en la superficie interna. */
    @ExceptionHandler(AccountSuspensionConflictException.class)
    public ResponseEntity<?> handleSuspensionConflict(AccountSuspensionConflictException ex, HttpServletRequest req) {
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorResponse(409, ex.code(), ex.getMessage()));
        }
        return build(HttpStatus.CONFLICT, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(AccessForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(AccessForbiddenException ex) {
        return build(HttpStatus.FORBIDDEN, ex.code(), ex.getMessage());
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiError> handleRateLimit(RateLimitExceededException ex) {
        return build(HttpStatus.TOO_MANY_REQUESTS, ex.code(), ex.getMessage());
    }

    /** I-3: el 404 tambien distingue superficie. Los endpoints entre
     *  microservicios usan el {@code {status, error, message}} de la seccion 10
     *  del plan; los publicos usan {@link ApiError}, que lleva traceId. Antes
     *  devolvia siempre el formato interno, incluso en /auth/profile. */
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<?> handleUserNotFound(UserNotFoundException ex, HttpServletRequest req) {
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(404, "NOT_FOUND", ex.getMessage()));
        }
        return build(HttpStatus.NOT_FOUND, ex.code(), ex.getMessage());
    }

    @ExceptionHandler({InvalidEmailException.class, WeakPasswordException.class, InvalidUserException.class})
    public ResponseEntity<?> handleValidation(DomainException ex, HttpServletRequest req) {
        // Los endpoints internos hablan el {status, error, message} del plan;
        // los publicos el ApiError de observabilidad.
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse(400, "BAD_REQUEST", ex.getMessage()));
        }
        return build(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    /**
     * Rol desconocido o nombre de rol vacio. En la superficie interna responde
     * con el contrato {status, error, message} del plan, no con el ApiError
     * de observabilidad: es lo que esperan los endpoints entre microservicios.
     */
    @ExceptionHandler(InvalidRoleException.class)
    public ResponseEntity<?> handleInvalidRole(InvalidRoleException ex, HttpServletRequest req) {
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse(400, "BAD_REQUEST", ex.getMessage()));
        }
        return build(HttpStatus.BAD_REQUEST, ex.code(), ex.getMessage());
    }

    /** Los endpoints internos hablan el {status, error, message} del plan;
     *  los publicos el ApiError de observabilidad. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleBeanValidation(MethodArgumentNotValidException ex,
                                                  HttpServletRequest req) {
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse(400, "BAD_REQUEST", "Datos de entrada inválidos"));
        }
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Datos de entrada inválidos");
    }

    /** Cuerpo que no se puede leer: no es JSON, o trae un tipo que no calza
     *  (texto donde va un objeto). Es un error del llamador, pero sin esto caía
     *  en handleGeneric y respondía 500. Vale para todos los endpoints con
     *  cuerpo, no solo para el perfil. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleUnreadableBody(HttpMessageNotReadableException ex,
                                                  HttpServletRequest req) {
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse(400, "BAD_REQUEST", "Cuerpo de la petición inválido"));
        }
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Cuerpo de la petición inválido");
    }

    /** Parámetro de query con tipo equivocado, p. ej. ?ids=abc en el endpoint
     *  batch. Sin esto caería en handleGeneric y devolvería un 500 por un
     *  error del llamador.
     *
     *  <p>Responde en el formato que corresponda a la superficie: los
     *  endpoints entre microservicios usan el {@code {status, error, message}}
     *  de MIGRATION_PLAN §10; los públicos usan {@link ApiError}, que lleva
     *  traceId para el dashboard de observabilidad. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<?> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                HttpServletRequest req) {
        String message = "Parámetro inválido: " + ex.getName();
        if (isInternal(req)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ErrorResponse(400, "BAD_REQUEST", message));
        }
        return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    /** Los endpoints bajo /api/internal/** hablan el contrato de errores del
     *  plan de migración; el resto habla el de observabilidad. */
    private static boolean isInternal(HttpServletRequest req) {
        return req != null && req.getRequestURI() != null
                && req.getRequestURI().startsWith("/api/internal/");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(Exception ex, HttpServletRequest req) {
        String traceId = TraceContext.currentTraceId();
        log.error("Unhandled exception traceId={} path={}", traceId, req.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Error interno", traceId);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message) {
        return build(status, code, message, TraceContext.currentTraceId());
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String code, String message, String traceId) {
        return ResponseEntity.status(status).body(
                new ApiError(code, SERVICE, traceId, message));
    }
}
