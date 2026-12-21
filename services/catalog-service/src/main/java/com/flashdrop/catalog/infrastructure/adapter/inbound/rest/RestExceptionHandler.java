package com.flashdrop.catalog.infrastructure.adapter.inbound.rest;

import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.flashdrop.catalog.domain.exception.LocalContextRequiredException;
import com.flashdrop.catalog.domain.exception.ResourceNotFoundException;
import com.flashdrop.catalog.domain.exception.ImageStorageException;
import com.flashdrop.catalog.domain.exception.OwnerAlreadyAssignedException;
import com.flashdrop.catalog.domain.exception.OwnershipAccessDeniedException;
import com.flashdrop.catalog.domain.exception.PayloadTooLargeException;
import com.flashdrop.catalog.domain.exception.RestaurantPauseConflictException;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.RestaurantPauseConflictResponse;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.SupportRestaurantSummary;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.ErrorResponse;
import com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto.LocalContextRequiredResponse;

@RestControllerAdvice
public class RestExceptionHandler {

    @ExceptionHandler(RestaurantPauseConflictException.class)
    public ResponseEntity<RestaurantPauseConflictResponse> handlePauseConflict(RestaurantPauseConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new RestaurantPauseConflictResponse(
                409, "RESTAURANT_PAUSE_CONFLICT", exception.getMessage(),
                exception.getRestaurant() == null ? null
                        : SupportRestaurantSummary.fromDomain(exception.getRestaurant(), exception.getMoment())));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "El parametro '" + exception.getName() + "' tiene un formato invalido");
    }

    @ExceptionHandler(OwnerAlreadyAssignedException.class)
    public ResponseEntity<ErrorResponse> handleOwnerConflict(OwnerAlreadyAssignedException exception) {
        return error(HttpStatus.CONFLICT, "CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException exception) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));

        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException exception) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(OwnershipAccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleOwnershipAccessDenied(
            OwnershipAccessDeniedException exception
    ) {
        return error(HttpStatus.FORBIDDEN, "FORBIDDEN", exception.getMessage());
    }

    @ExceptionHandler(LocalContextRequiredException.class)
    public ResponseEntity<LocalContextRequiredResponse> handleLocalContextRequired(
            LocalContextRequiredException exception
    ) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new LocalContextRequiredResponse(
                        HttpStatus.BAD_REQUEST.value(),
                        "LOCAL_CONTEXT_REQUIRED",
                        exception.getMessage(),
                        exception.getAvailableStores().stream()
                                .map(LocalContextRequiredResponse.AvailableRestaurant::fromDomain)
                                .toList()
                ));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException exception) {
        return error(
                HttpStatus.BAD_REQUEST,
                "BAD_REQUEST",
                "La solicitud no cumple las reglas de integridad del catalogo"
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableMessage(HttpMessageNotReadableException exception) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "El cuerpo de la solicitud no es valido");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException exception) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "La imagen supera el limite de 2 MB");
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    public ResponseEntity<ErrorResponse> handlePayloadTooLarge(PayloadTooLargeException exception) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", exception.getMessage());
    }

    @ExceptionHandler(ImageStorageException.class)
    public ResponseEntity<ErrorResponse> handleImageStorage(ImageStorageException exception) {
        return error(HttpStatus.BAD_GATEWAY, "IMAGE_STORAGE_ERROR", exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Error interno del servicio");
    }

    private ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(
                        status.value(),
                        code,
                        message
                ));
    }
}
