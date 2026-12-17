package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.dto.ApiResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.usecase.GetSupportDeliveryPersonsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/support/delivery-persons")
public class InternalSupportDeliveryPersonsController {

    private static final Logger log = LoggerFactory.getLogger(InternalSupportDeliveryPersonsController.class);

    private final GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;

    public InternalSupportDeliveryPersonsController(
            GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase) {
        this.getSupportDeliveryPersonsUseCase = getSupportDeliveryPersonsUseCase;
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
}
