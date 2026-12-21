package cl.flashdrop.orders.infrastructure.api.dto.response;

import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Lista del buscador de soporte. Sin direccion, telefono ni correo. Pueden venir en {@code null}:
 * {@code restaurantName} y {@code clientName} (si catalog o auth no responden), {@code commune}, {@code courierId},
 * {@code cancelReason} y {@code cancelReasonText}.
 */
public record SupportOrderSearchResponse(List<Item> items, int page, int size, long totalElements, int totalPages) {

    public record Item(Long id, String code, String status, OffsetDateTime createdAt, Long restaurantId,
                       String restaurantName, String clientName, String commune, Long courierId, BigDecimal total,
                       String cancelReason, String cancelReasonText) {
    }

    public static SupportOrderSearchResponse from(SearchSupportOrdersUseCase.Result result) {
        return new SupportOrderSearchResponse(result.items().stream().map(SupportOrderSearchResponse::item).toList(),
                result.page(), result.size(), result.totalElements(), result.totalPages());
    }

    private static Item item(SearchSupportOrdersUseCase.Item item) {
        SupportOrderRow row = item.row();
        long id = IdConverter.toLong(row.orderId());
        return new Item(id, "FD-" + id, row.status().getValue(), row.createdAt(),
                IdConverter.toLong(row.restaurantId()), item.restaurantName(), item.clientName(), row.commune(),
                row.courierId() == null ? null : IdConverter.toLong(row.courierId()), row.total(),
                row.cancelReason(), row.cancelReasonText());
    }
}
