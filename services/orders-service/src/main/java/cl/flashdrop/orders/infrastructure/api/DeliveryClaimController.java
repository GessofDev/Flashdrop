package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.ClaimDeliveryOrdersUseCase;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.dto.request.InternalClaimRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Controlador interno de Orders para el flujo de claim delegado por Delivery Service.
 *
 * <p>Expone {@code POST /api/internal/orders/claim}, protegido automáticamente por
 * {@link cl.flashdrop.orders.config.InternalApiKeyFilter} (cubre todo el prefijo
 * {@code /api/internal/}; no requiere configuración adicional).</p>
 *
 * <p>Uses the courier already resolved by Delivery to avoid calling back into
 * Delivery while it holds route locks. Legacy internal callers without a
 * resolved ID retain the userId lookup. Never expose this trusted DTO through
 * the public claim endpoint.</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/internal/orders")
@RequiredArgsConstructor
public class DeliveryClaimController {

    private final ClaimDeliveryOrdersUseCase claimDeliveryOrdersUseCase;

    @PostMapping("/claim")
    public ApiResponse<Void> claim(@Valid @RequestBody InternalClaimRequest request) {
        log.debug("POST /api/internal/orders/claim userId={} deliveryPersonId={} orderIds={}",
                request.userId(), request.deliveryPersonId(), request.orderIds());

        UUID userId = IdConverter.toUuid(request.userId());
        List<UUID> orderIds = request.orderIds().stream()
                .map(IdConverter::toUuid)
                .collect(Collectors.toList());

        if (request.deliveryPersonId() == null) {
            claimDeliveryOrdersUseCase.execute(userId, orderIds);
        } else {
            claimDeliveryOrdersUseCase.executeForDelivery(IdConverter.toUuid(request.deliveryPersonId()), orderIds);
        }
        return ApiResponse.success("Pedido reclamado");
    }
}
