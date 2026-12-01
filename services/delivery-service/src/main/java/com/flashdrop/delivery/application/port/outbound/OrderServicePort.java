package com.flashdrop.delivery.application.port.outbound;

import java.math.BigDecimal;
import java.util.List;

public interface OrderServicePort {

    List<OrderInfo> getOrdersByIds(List<Long> orderIds);

    boolean areOrdersFromSameRestaurant(List<Long> orderIds);

    /**
     * Datos del pedido que delivery necesita. {@code restaurantName} y {@code total} pueden
     * ser null si orders-service o el local no los entregan.
     */
    record OrderInfo(Long id, Long restaurantId, String pickupAddress, String deliveryAddress, String code,
                     String restaurantName, BigDecimal total) {

        public OrderInfo(Long id, Long restaurantId, String pickupAddress, String deliveryAddress, String code) {
            this(id, restaurantId, pickupAddress, deliveryAddress, code, null, null);
        }
    }
}
