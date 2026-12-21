package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.dto.ApiResponse;
import com.flashdrop.delivery.application.dto.BlockDeliveryPersonRequest;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.dto.UnblockDeliveryPersonRequest;
import com.flashdrop.delivery.application.usecase.GetSupportDeliveryPersonsUseCase;
import com.flashdrop.delivery.application.usecase.ManageSupportDeliveryPersonBlockUseCase;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/support/delivery-persons")
public class InternalSupportDeliveryPersonsController {

    private static final Logger log = LoggerFactory.getLogger(InternalSupportDeliveryPersonsController.class);

    private final GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;
    private final ManageSupportDeliveryPersonBlockUseCase manageSupportDeliveryPersonBlockUseCase;

    public InternalSupportDeliveryPersonsController(
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase,
            ManageSupportDeliveryPersonBlockUseCase manageSupportDeliveryPersonBlockUseCase) {
        this.getSupportDeliveryPersonsUseCase = getSupportDeliveryPersonsUseCase;
        this.manageSupportDeliveryPersonBlockUseCase = manageSupportDeliveryPersonBlockUseCase;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<SupportDeliveryPersonPageResponse>> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        log.info("GET /api/internal/support/delivery-persons page={} size={}", page, size);
        SupportDeliveryPersonPageResponse response = getSupportDeliveryPersonsUseCase.list(q, page, size);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SupportDeliveryPersonDetailResponse>> getById(
            @PathVariable Long id) {
        log.info("GET /api/internal/support/delivery-persons/{}", id);
        SupportDeliveryPersonDetailResponse response = getSupportDeliveryPersonsUseCase.getById(id);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/{id}/block")
    public ResponseEntity<ApiResponse<SupportDeliveryPersonDetailResponse>> block(
            @PathVariable Long id,
            @RequestHeader(value = "X-Support-Actor", required = false) String actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody BlockDeliveryPersonRequest request) {
        log.info("POST /api/internal/support/delivery-persons/{}/block actor={} force={}", id, actor, request.force());
        SupportDeliveryPersonDetailResponse response = manageSupportDeliveryPersonBlockUseCase.block(
                id,
                actor,
                idempotencyKey,
                request.reason(),
                request.force());
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/{id}/unblock")
    public ResponseEntity<ApiResponse<SupportDeliveryPersonDetailResponse>> unblock(
            @PathVariable Long id,
            @RequestHeader(value = "X-Support-Actor", required = false) String actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody UnblockDeliveryPersonRequest request) {
        log.info("POST /api/internal/support/delivery-persons/{}/unblock actor={}", id, actor);
        SupportDeliveryPersonDetailResponse response = manageSupportDeliveryPersonBlockUseCase.unblock(
                id,
                actor,
                idempotencyKey,
                request.reason());
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
