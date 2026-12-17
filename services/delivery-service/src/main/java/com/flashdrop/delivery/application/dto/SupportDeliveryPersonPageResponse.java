package com.flashdrop.delivery.application.dto;

import java.util.List;

public record SupportDeliveryPersonPageResponse(
        List<SupportDeliveryPersonItemResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
