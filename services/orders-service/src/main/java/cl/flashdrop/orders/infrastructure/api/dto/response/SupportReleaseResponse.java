package cl.flashdrop.orders.infrastructure.api.dto.response;

public record SupportReleaseResponse(Long orderId, Long courierId, String orderStatus, boolean alreadyReleased) {
}
