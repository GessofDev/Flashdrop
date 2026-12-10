package cl.flashdrop.orders.infrastructure.api.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

/**
 * DTO de entrada para el endpoint interno de claim delegado por Delivery Service
 * ({@code POST /api/internal/orders/claim}).
 *
 * <p>Delivery resolves the courier from the validated JWT and supplies its
 * {@code deliveryPersonId}; {@code userId} remains the audit identity.
 * Older callers may omit the resolved ID and use the legacy profile lookup.
 * This trusted contract is internal-only, protected by X-Internal-Api-Key.</p>
 *
 * <p>Long extremo a extremo en el wire (D3): sin UUID cruzando el límite entre
 * servicios.</p>
 */
public record InternalClaimRequest(

        @NotNull(message = "El userId es obligatorio")
        Long userId,

        @NotEmpty(message = "Debe indicar al menos un pedido")
        List<@NotNull(message = "orderIds no puede contener valores nulos") Long> orderIds,

        @Positive(message = "El deliveryPersonId debe ser positivo")
        Long deliveryPersonId

) {
}
