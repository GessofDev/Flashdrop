package cl.flashdrop.orders.infrastructure.api.dto.response;

import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.StatusChange;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.domain.model.DeliveryOperation;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Refund;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** Detalle de un pedido para el portal de soporte. Sin codigo de entrega. */
public record SupportOrderDetailResponse(
        Long id,
        String code,
        String status,
        String receptionMode,
        OffsetDateTime createdAt,
        OffsetDateTime acceptedAt,
        OffsetDateTime cancelledAt,
        String cancelReason,
        String cancelReasonText,
        String address,
        String commune,
        Long restaurantId,
        String restaurantName,
        Long clientId,
        String clientName,
        Long courierId,
        BigDecimal subtotal,
        BigDecimal deliveryFee,
        BigDecimal total,
        List<Line> items,
        List<Event> deliveryEvents,
        List<RefundRow> refunds,
        String paymentMethod,
        OffsetDateTime deliveredAt,
        List<StatusRow> statusHistory) {

    public record Line(Long productId, String name, int quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    public record Event(Long id, String type, String state, String actorRole, String actorEmail, String reason,
                        String previousStatus, String resultingStatus, OffsetDateTime createdAt) {
    }

    public record StatusRow(String previousStatus, String status, OffsetDateTime at, String actorRole) {
    }

    public record RefundRow(Long id, String type, BigDecimal amount, String reason, String status,
                            OffsetDateTime createdAt) {
    }

    public static SupportOrderDetailResponse from(SupportOrderDetailUseCase.Detail detail) {
        Order o = detail.order();
        return new SupportOrderDetailResponse(
                IdConverter.toLong(o.getId()), o.code(), o.getStatus().getValue(),
                o.getReceptionMode() == null ? null : o.getReceptionMode().name(),
                o.getCreatedAt(), o.getAcceptedAt(), o.getCancelledAt(), o.getCancelReason(), o.getCancelReasonText(),
                o.getAddress(), o.getCommune(),
                IdConverter.toLong(o.getRestaurantId()),
                o.getRestaurantInfo() == null ? null : o.getRestaurantInfo().getName(),
                IdConverter.toLong(o.getClientId()),
                o.getClientInfo() == null ? null : o.getClientInfo().supportName(),
                o.getDeliveryId() == null ? null : IdConverter.toLong(o.getDeliveryId()),
                o.getSubtotal(), o.getDeliveryFee(), o.getTotal(),
                o.getItems() == null ? List.of() : o.getItems().stream()
                        .map(i -> new Line(i.getProductId() == null ? null : IdConverter.toLong(i.getProductId()),
                                i.getProductName(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal()))
                        .toList(),
                detail.deliveryEvents().stream().map(SupportOrderDetailResponse::event).toList(),
                detail.refunds().stream().map(SupportOrderDetailResponse::refund).toList(),
                o.getPaymentMethod() == null ? null : o.getPaymentMethod().getValue(),
                deliveredAt(o, detail.statusHistory()),
                detail.statusHistory().stream().map(SupportOrderDetailResponse::statusRow).toList());
    }

    /** La hora del codigo verificado; en las entregas sin codigo, la del cambio a Entregado en el historial. */
    private static OffsetDateTime deliveredAt(Order o, List<StatusChange> history) {
        if (o.getDeliveryCodeVerifiedAt() != null) {
            return o.getDeliveryCodeVerifiedAt();
        }
        return history.stream().filter(change -> change.status() == OrderStatus.ENTREGADO)
                .map(StatusChange::at).reduce((first, second) -> second).orElse(null);
    }

    private static StatusRow statusRow(StatusChange change) {
        return new StatusRow(change.previousStatus() == null ? null : change.previousStatus().getValue(),
                change.status().getValue(), change.at(), change.actor().name());
    }

    private static Event event(DeliveryOperation op) {
        return new Event(op.id(), op.operationType().name(), op.state().name(),
                op.actorRole() == null ? null : op.actorRole().name(), op.actorEmail(), op.reason(),
                op.previousStatus() == null ? null : op.previousStatus().getValue(),
                op.resultingStatus() == null ? null : op.resultingStatus().getValue(), op.createdAt());
    }

    private static RefundRow refund(Refund r) {
        return new RefundRow(r.getId(), r.getType().name(), r.getAmount(), r.getReason().name(), r.getStatus().name(),
                r.getCreatedAt());
    }
}
