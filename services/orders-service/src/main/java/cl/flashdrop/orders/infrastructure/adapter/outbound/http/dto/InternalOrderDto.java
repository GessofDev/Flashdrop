package cl.flashdrop.orders.infrastructure.adapter.outbound.http.dto;

import java.math.BigDecimal;

/**
 * DTO de salida del contrato interno orders C-8.
 *
 * <p>Expondido por orders-service a sus consumidores internos. Usa {@code Long} como
 * identificador externo (convención UUID↔Long); la conversión al dominio ({@code UUID})
 * la realiza {@code IdConverter} dentro del adapter/repositorio.</p>
 *
 * <p>Campos y nombres según el contrato C-8 definido en {@code MIGRATION_PLAN.md}
 * (sección 8.3): {@code id, clientId, restaurantId, deliveryId, status, address}.</p>
 *
 * <p>Campos agregados (todos opcionales para el consumidor): {@code commune};
 * {@code code} (el código visible, p. ej. {@code FD-124}), {@code total} (total del
 * pedido en pesos) y {@code deliveryFee} (tarifa de envío cobrada). Son aditivos:
 * un consumidor que no los lee no cambia.</p>
 */
public record InternalOrderDto(
        Long id,
        Long clientId,
        Long restaurantId,
        Long deliveryId,
        String status,
        String address,
        String commune,
        String code,
        BigDecimal total,
        BigDecimal deliveryFee
) {

    public InternalOrderDto(Long id, Long clientId, Long restaurantId, Long deliveryId, String status, String address) {
        this(id, clientId, restaurantId, deliveryId, status, address, null, null, null, null);
    }

    public InternalOrderDto(Long id, Long clientId, Long restaurantId, Long deliveryId, String status,
                            String address, String commune) {
        this(id, clientId, restaurantId, deliveryId, status, address, commune, null, null, null);
    }

    public InternalOrderDto(Long id, Long clientId, Long restaurantId, Long deliveryId, String status,
                            String address, String commune, String code, BigDecimal total) {
        this(id, clientId, restaurantId, deliveryId, status, address, commune, code, total, null);
    }
}
