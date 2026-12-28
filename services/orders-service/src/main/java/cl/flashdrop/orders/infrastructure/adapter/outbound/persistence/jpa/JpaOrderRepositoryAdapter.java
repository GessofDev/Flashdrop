package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.exception.DuplicateOrderRequestException;
import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderItem;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.PaymentMethod;
import cl.flashdrop.orders.domain.model.ReceptionMode;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderDeliveryCodeAttemptEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.entity.OrderItemEntity;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderDeliveryCodeAttemptRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderItemRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Repository
@Profile({"postgres", "default"})
@RequiredArgsConstructor
public class JpaOrderRepositoryAdapter implements OrderRepositoryPort {

    private static final String IDEMPOTENCY_CONSTRAINT = "uq_orders_client_idempotency";

    private final SpringDataOrderRepository orderRepository;
    private final SpringDataOrderItemRepository orderItemRepository;
    private final SpringDataOrderDeliveryCodeAttemptRepository deliveryCodeAttemptRepository;

    @Override
    @Transactional
    public Order save(Order order) {
        log.debug("JpaOrderRepositoryAdapter: guardando pedido");
        OrderEntity orderEntity = OrderEntity.builder()
                .id(order.getId() != null ? IdConverter.toLong(order.getId()) : null)
                .clientId(IdConverter.toLong(order.getClientId()))
                .restaurantId(IdConverter.toLong(order.getRestaurantId()))
                .deliveryId(order.getDeliveryId() != null ? IdConverter.toLong(order.getDeliveryId()) : null)
                .status(order.getStatus().getValue())
                .address(order.getAddress())
                .commune(order.getCommune())
                .deliveryLatitude(order.getDeliveryLatitude())
                .deliveryLongitude(order.getDeliveryLongitude())
                .distanceKm(order.getDistanceKm())
                .estimatedMinutes(order.getEstimatedMinutes())
                .subtotal(order.getSubtotal())
                .deliveryFee(order.getDeliveryFee())
                .total(order.getTotal())
                .paymentMethod(order.getPaymentMethod().getValue())
                .createdAt(order.getCreatedAt() != null ? order.getCreatedAt() : OffsetDateTime.now())
                .receptionMode(order.getReceptionMode().name())
                .deliveryCodeVersion(order.getDeliveryCodeVersion())
                .deliveryCodeAttempts(order.getDeliveryCodeAttempts())
                .deliveryCodeVerifiedAt(order.getDeliveryCodeVerifiedAt())
                .idempotencyKey(order.getIdempotencyKey())
                .paymentExpiresAt(order.getPaymentExpiresAt())
                .storeResponseDueAt(order.getStoreResponseDueAt())
                .acceptedAt(order.getAcceptedAt())
                .courierDueAt(order.getCourierDueAt())
                .cancelReason(order.getCancelReason())
                .cancelReasonText(order.getCancelReasonText())
                .cancelledAt(order.getCancelledAt())
                .build();

        OrderEntity savedOrder;
        try {
            savedOrder = orderRepository.save(orderEntity);
        } catch (DataIntegrityViolationException ex) {
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                if (order.getId() == null && cause instanceof ConstraintViolationException violation
                        && IDEMPOTENCY_CONSTRAINT.equals(violation.getConstraintName())
                        && "23505".equals(violation.getSQLState())) {
                    throw new DuplicateOrderRequestException(ex);
                }
            }
            throw ex;
        }
        Long orderId = savedOrder.getId();

        // Las lineas se escriben una sola vez, al crear el pedido. Guardar de nuevo un pedido existente
        // (soltarlo, anularlo tras el retiro) no debe volver a insertarlas.
        if (order.getId() != null) {
            List<OrderItemEntity> storedItems = orderItemRepository.findByOrderId(orderId);
            if (!storedItems.isEmpty()) {
                return mapToOrder(savedOrder, storedItems);
            }
        }

        List<OrderItemEntity> itemEntities = new ArrayList<>();
        if (order.getItems() != null) {
            for (OrderItem item : order.getItems()) {
                OrderItemEntity itemEntity = OrderItemEntity.builder()
                        .orderId(orderId)
                        .productId(IdConverter.toLong(item.getProductId()))
                        .productName(item.getProductName())
                        .productDescription(item.getProductDescription())
                        .productImage(item.getProductImage())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .total(item.getLineTotal())
                        .build();
                itemEntities.add(itemEntity);
            }
        }
        List<OrderItemEntity> savedItems = orderItemRepository.saveAll(itemEntities);
        return mapToOrder(savedOrder, savedItems);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> findById(UUID id) {
        if (id == null) return Optional.empty();
        long rawId = IdConverter.toLong(id);
        log.debug("JpaOrderRepositoryAdapter: buscando pedido id={}", rawId);
        Optional<OrderEntity> orderOpt = orderRepository.findById(rawId);
        if (orderOpt.isEmpty()) return Optional.empty();

        List<OrderItemEntity> items = orderItemRepository.findByOrderId(rawId);
        return Optional.of(mapToOrder(orderOpt.get(), items));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findAll(UUID restaurantId) {
        List<OrderEntity> orders;
        if (restaurantId != null) {
            long rawRestId = IdConverter.toLong(restaurantId);
            orders = orderRepository.findByRestaurantId(rawRestId);
        } else {
            orders = orderRepository.findAll();
        }
        return mapWithItems(orders);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findVisibleToStore(UUID restaurantId) {
        if (restaurantId == null) return List.of();
        return mapWithItems(orderRepository.findByRestaurantIdAndStatusNotOrderByCreatedAtDesc(
                IdConverter.toLong(restaurantId), OrderStatus.PENDIENTE_PAGO.getValue()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findVisibleToStore(UUID restaurantId, Collection<OrderStatus> statuses) {
        if (restaurantId == null || statuses == null || statuses.isEmpty()) return List.of();
        // La tienda nunca ve un pedido sin pagar, aunque lo pida en el filtro.
        List<String> values = statuses.stream()
                .filter(status -> status != OrderStatus.PENDIENTE_PAGO)
                .map(OrderStatus::getValue)
                .toList();
        if (values.isEmpty()) return List.of();
        return mapWithItems(orderRepository.findByRestaurantIdAndStatusInOrderByCreatedAtDesc(
                IdConverter.toLong(restaurantId), values));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> findByClientIdAndIdempotencyKey(UUID clientId, String idempotencyKey) {
        if (clientId == null || idempotencyKey == null || idempotencyKey.isBlank()) return Optional.empty();
        return orderRepository.findByClientIdAndIdempotencyKey(IdConverter.toLong(clientId), idempotencyKey)
                .map(entity -> mapToOrder(entity, orderItemRepository.findByOrderId(entity.getId())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByClientId(UUID clientId) {
        if (clientId == null) return List.of();
        return mapWithItems(orderRepository.findByClientIdOrderByCreatedAtDesc(IdConverter.toLong(clientId)));
    }

    private static final List<String> TERMINAL_STATUSES = List.of(
            OrderStatus.ENTREGADO.getValue(), OrderStatus.CANCELADO.getValue(), OrderStatus.RECHAZADO.getValue());

    /**
     * Para tienda y repartidor, un pedido que espera el pago todavia no cuenta como "en curso".
     * Para el cliente si cuenta (es su pedido vigente).
     */
    private static final List<String> NOT_ACTIVE_FOR_OPERATORS = List.of(
            OrderStatus.ENTREGADO.getValue(), OrderStatus.CANCELADO.getValue(), OrderStatus.RECHAZADO.getValue(),
            OrderStatus.PENDIENTE_PAGO.getValue());

    @Override
    @Transactional(readOnly = true)
    public int countActiveByClient(UUID clientId) {
        if (clientId == null) return 0;
        return (int) orderRepository.countByClientIdAndStatusNotIn(IdConverter.toLong(clientId), TERMINAL_STATUSES);
    }

    @Override
    @Transactional(readOnly = true)
    public int countActiveByRestaurant(UUID restaurantId) {
        if (restaurantId == null) return 0;
        return (int) orderRepository.countByRestaurantIdAndStatusNotIn(IdConverter.toLong(restaurantId), NOT_ACTIVE_FOR_OPERATORS);
    }

    @Override
    @Transactional(readOnly = true)
    public int countActiveByDeliveryPerson(UUID deliveryId) {
        if (deliveryId == null) return 0;
        return (int) orderRepository.countByDeliveryIdAndStatusNotIn(IdConverter.toLong(deliveryId), NOT_ACTIVE_FOR_OPERATORS);
    }

    @Override
    @Transactional
    public int anonymizeAddressesByClient(UUID clientId) {
        if (clientId == null) return 0;
        return orderRepository.anonymizeAddressesByClient(IdConverter.toLong(clientId));
    }

    @Override
    @Transactional
    public void updateStatus(UUID orderId, OrderStatus status) {
        if (orderId == null || status == null) return;
        long rawId = IdConverter.toLong(orderId);
        orderRepository.findById(rawId).ifPresent(entity -> {
            entity.setStatus(status.getValue());
            orderRepository.save(entity);
        });
    }

    @Override
    @Transactional
    public boolean updateStatusIfCurrent(UUID id, OrderStatus expected, OrderStatus status) {
        return orderRepository.updateStatusIfCurrent(IdConverter.toLong(id), expected.getValue(), status.getValue()) == 1;
    }

    @Override
    @Transactional
    public boolean acceptByStore(UUID orderId, OrderStatus expected, OrderStatus status,
                                 OffsetDateTime acceptedAt, OffsetDateTime courierDueAt) {
        return orderRepository.acceptByStore(IdConverter.toLong(orderId), expected.getValue(), status.getValue(),
                acceptedAt, courierDueAt) == 1;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findCourierWaitOverdue(OffsetDateTime now, int limit) {
        return mapWithItems(orderRepository.findCourierWaitOverdue(
                List.of(OrderStatus.LISTO_PARA_RETIRO.getValue()),
                now, PageRequest.of(0, limit)));
    }

    @Override
    @Transactional
    public void recordRejectionReason(UUID orderId, CancellationReason reason, String text, OffsetDateTime now) {
        orderRepository.recordRejectionReason(IdConverter.toLong(orderId), reason.name(), text, now);
    }

    @Override
    @Transactional
    public void startStoreResponseWindow(UUID orderId, OffsetDateTime dueAt) {
        orderRepository.startStoreResponseWindow(IdConverter.toLong(orderId), dueAt);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findPaymentOverdue(OffsetDateTime now, int limit) {
        return mapWithItems(orderRepository.findPaymentOverdue(OrderStatus.PENDIENTE_PAGO.getValue(), now,
                PageRequest.of(0, limit)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findStoreResponseOverdue(OffsetDateTime now, int limit) {
        return mapWithItems(orderRepository.findStoreResponseOverdue(OrderStatus.NUEVO_PEDIDO.getValue(), now,
                PageRequest.of(0, limit)));
    }

    @Override
    @Transactional
    public boolean cancelStoreTimeout(UUID orderId, OrderStatus expected, CancellationReason reason,
                                      OffsetDateTime now) {
        return orderRepository.cancelStoreTimeout(IdConverter.toLong(orderId), expected.getValue(),
                OrderStatus.CANCELADO.getValue(), reason.name(), now) == 1;
    }

    @Override
    @Transactional
    public boolean cancelUnattended(UUID orderId, OrderStatus expected, CancellationReason reason, OffsetDateTime now) {
        return orderRepository.cancelUnattended(IdConverter.toLong(orderId), expected.getValue(),
                OrderStatus.CANCELADO.getValue(), reason.name(), now) == 1;
    }

    @Override
    @Transactional
    public void resetCourierDeadline(UUID orderId, OffsetDateTime courierDueAt) {
        orderRepository.resetCourierDeadline(IdConverter.toLong(orderId), courierDueAt);
    }

    @Override
    @Transactional
    public boolean confirmPayment(UUID orderId) {
        return orderRepository.updateStatusIfCurrent(IdConverter.toLong(orderId),
                OrderStatus.PENDIENTE_PAGO.getValue(), OrderStatus.NUEVO_PEDIDO.getValue()) == 1;
    }

    @Override
    @Transactional
    public boolean markReadyForPickup(UUID orderId, OrderStatus expected, OffsetDateTime now, OffsetDateTime courierDueAt) {
        return orderRepository.markReadyForPickup(IdConverter.toLong(orderId), expected.getValue(),
                OrderStatus.LISTO_PARA_RETIRO.getValue(), now, courierDueAt) == 1;
    }

    @Override
    @Transactional
    public Optional<Order> findByIdForUpdate(UUID id) {
        if (id == null) return Optional.empty();
        long rawId = IdConverter.toLong(id);
        return orderRepository.findByIdForUpdate(rawId)
                .map(entity -> mapToOrder(entity, orderItemRepository.findByOrderId(rawId)));
    }

    @Override
    @Transactional
    public void updateDeliveryCodeState(Order order) {
        if (order == null || order.getId() == null) return;
        orderRepository.findById(IdConverter.toLong(order.getId())).ifPresent(entity -> {
            entity.setDeliveryCodeVersion(order.getDeliveryCodeVersion());
            entity.setDeliveryCodeAttempts(order.getDeliveryCodeAttempts());
            entity.setDeliveryCodeVerifiedAt(order.getDeliveryCodeVerifiedAt());
            orderRepository.save(entity);
        });
    }

    @Override
    @Transactional
    public void recordDeliveryCodeAttempt(UUID orderId, UUID deliveryId, int codeVersion, boolean success) {
        deliveryCodeAttemptRepository.save(OrderDeliveryCodeAttemptEntity.builder()
                .orderId(IdConverter.toLong(orderId))
                .deliveryId(deliveryId != null ? IdConverter.toLong(deliveryId) : null)
                .codeVersion(codeVersion)
                .success(success)
                .attemptedAt(OffsetDateTime.now())
                .build());
    }

    @Override
    @Transactional
    public int claimOrders(List<UUID> orderIds, UUID deliveryId) {
        if (orderIds == null || orderIds.isEmpty() || deliveryId == null) {
            return 0;
        }
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).collect(Collectors.toList());
        Long rawDeliveryId = IdConverter.toLong(deliveryId);

        // Una sola sentencia condicional (delivery_id IS NULL): atómica frente a dos repartidores
        // simultáneos. Si devuelve menos que lo pedido, el use case aborta y revierte.
        return orderRepository.claimUnassigned(rawDeliveryId, rawIds);
    }

    @Override
    @Transactional(readOnly = true)
    public int countActiveOrdersByDelivery(UUID deliveryId) {
        if (deliveryId == null) return 0;
        long rawDeliveryId = IdConverter.toLong(deliveryId);
        List<String> activeStatuses = List.of(
                OrderStatus.LISTO_PARA_RETIRO.getValue(),
                OrderStatus.EN_CAMINO.getValue(),
                OrderStatus.RETIRADO.getValue()
        );
        return (int) orderRepository.countByDeliveryIdAndStatusIn(rawDeliveryId, activeStatuses);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByIdsForClaim(List<UUID> orderIds) {
        return findByIds(orderIds);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByIds(List<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) return List.of();
        List<Long> rawIds = orderIds.stream().map(IdConverter::toLong).collect(Collectors.toList());
        return mapWithItems(orderRepository.findByIdIn(rawIds));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findAvailableForDelivery(UUID restaurantId, int limit) {
        if (restaurantId == null || limit < 1) return List.of();
        List<OrderEntity> orders = orderRepository.findByRestaurantIdAndStatusAndDeliveryIdIsNullOrderByCreatedAtAsc(
                IdConverter.toLong(restaurantId), OrderStatus.LISTO_PARA_RETIRO.getValue(), PageRequest.of(0, limit));
        return mapWithItems(orders);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByRestaurantAndStatusAndCreatedAtBetween(
            UUID restaurantId, Collection<OrderStatus> statuses, OffsetDateTime from, OffsetDateTime to) {
        if (restaurantId == null || statuses == null || statuses.isEmpty() || from == null || to == null) {
            return List.of();
        }
        List<String> rawStatuses = statuses.stream().map(OrderStatus::getValue).collect(Collectors.toList());
        return mapWithItems(orderRepository.findByRestaurantIdAndStatusInAndCreatedAtBetween(
                IdConverter.toLong(restaurantId), rawStatuses, from, to));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByRestaurantAndCreatedAtBetween(
            UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        if (restaurantId == null || from == null || to == null) {
            return List.of();
        }
        return mapWithItems(orderRepository.findByRestaurantIdAndCreatedAtBetweenOrderByCreatedAtDesc(
                IdConverter.toLong(restaurantId), from, to));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findHeadersByRestaurantAndCreatedAtBetween(
            UUID restaurantId, OffsetDateTime from, OffsetDateTime to) {
        if (restaurantId == null || from == null || to == null) {
            return List.of();
        }
        return orderRepository.findByRestaurantIdAndCreatedAtBetweenOrderByCreatedAtDesc(
                        IdConverter.toLong(restaurantId), from, to).stream()
                .map(entity -> mapToOrder(entity, List.of()))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Set<UUID> findClientIdsOrderedBefore(
            UUID restaurantId, OffsetDateTime before, Collection<UUID> clientIds) {
        if (restaurantId == null || before == null || clientIds == null || clientIds.isEmpty()) {
            return java.util.Set.of();
        }
        List<Long> rawClientIds = clientIds.stream().map(IdConverter::toLong).toList();
        return orderRepository.findDistinctClientIdsByRestaurantIdBefore(
                        IdConverter.toLong(restaurantId), before, rawClientIds).stream()
                .map(IdConverter::toUuid)
                .collect(Collectors.toSet());
    }

    /** Mapea los pedidos cargando sus items en una sola consulta (evita N+1). */
    private List<Order> mapWithItems(List<OrderEntity> orders) {
        if (orders.isEmpty()) return List.of();

        List<Long> orderIds = orders.stream().map(OrderEntity::getId).collect(Collectors.toList());
        Map<Long, List<OrderItemEntity>> itemsByOrderId = orderItemRepository.findByOrderIdIn(orderIds).stream()
                .collect(Collectors.groupingBy(OrderItemEntity::getOrderId));

        return orders.stream()
                .map(o -> mapToOrder(o, itemsByOrderId.getOrDefault(o.getId(), List.of())))
                .collect(Collectors.toList());
    }

    private Order mapToOrder(OrderEntity entity, List<OrderItemEntity> itemEntities) {
        List<OrderItem> items = itemEntities.stream()
                .map(ie -> OrderItem.builder()
                        .id(IdConverter.toUuid(ie.getId()))
                        .productId(IdConverter.toUuid(ie.getProductId()))
                        .productName(ie.getProductName())
                        .productDescription(ie.getProductDescription())
                        .productImage(ie.getProductImage())
                        .quantity(ie.getQuantity())
                        .unitPrice(ie.getUnitPrice())
                        .lineTotal(ie.getTotal())
                        .build())
                .collect(Collectors.toList());

        return Order.builder()
                .id(IdConverter.toUuid(entity.getId()))
                .clientId(IdConverter.toUuid(entity.getClientId()))
                .restaurantId(IdConverter.toUuid(entity.getRestaurantId()))
                .deliveryId(entity.getDeliveryId() != null ? IdConverter.toUuid(entity.getDeliveryId()) : null)
                .status(OrderStatus.fromValue(entity.getStatus()))
                .address(entity.getAddress())
                .commune(entity.getCommune())
                .deliveryLatitude(entity.getDeliveryLatitude())
                .deliveryLongitude(entity.getDeliveryLongitude())
                .distanceKm(entity.getDistanceKm())
                .estimatedMinutes(entity.getEstimatedMinutes())
                .subtotal(entity.getSubtotal())
                .deliveryFee(entity.getDeliveryFee())
                .total(entity.getTotal())
                .paymentMethod(PaymentMethod.fromValue(entity.getPaymentMethod()))
                .createdAt(entity.getCreatedAt())
                .receptionMode(ReceptionMode.valueOf(entity.getReceptionMode()))
                .deliveryCodeVersion(entity.getDeliveryCodeVersion())
                .deliveryCodeAttempts(entity.getDeliveryCodeAttempts())
                .deliveryCodeVerifiedAt(entity.getDeliveryCodeVerifiedAt())
                .idempotencyKey(entity.getIdempotencyKey())
                .paymentExpiresAt(entity.getPaymentExpiresAt())
                .storeResponseDueAt(entity.getStoreResponseDueAt())
                .acceptedAt(entity.getAcceptedAt())
                .courierDueAt(entity.getCourierDueAt())
                .cancelReason(entity.getCancelReason())
                .cancelReasonText(entity.getCancelReasonText())
                .cancelledAt(entity.getCancelledAt())
                .items(items)
                .build();
    }
}
