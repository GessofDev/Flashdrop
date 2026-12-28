package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.CancellationReason;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.OrderStatus;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida para la persistencia de pedidos.
 *
 * Define el contrato que el dominio necesita para almacenar y consultar pedidos.
 * La implementaci\u00F3n actual es un cliente REST a Supabase/PostgREST; no
 * incluye gestion de rutas de delivery (esa responsabilidad pas\u00F3 a
 * {@link DeliveryPort}, resuelta v\u00EDa HTTP hacia Delivery).
 */
public interface OrderRepositoryPort {

    /**
     * Persiste un nuevo pedido y retorna la entidad con ID asignado.
     */
    Order save(Order order);

    /**
     * Busca un pedido por su ID.
     */
    Optional<Order> findById(UUID id);

    /**
     * Lista todos los pedidos, opcionalmente filtrados por restaurante.
     *
     * @param restaurantId null para listar todos los pedidos
     */
    List<Order> findAll(UUID restaurantId);

    /**
     * Pedidos de un restaurante tal como los ve la tienda: SIN los que estan en Pendiente de
     * pago (un pedido que nadie pago no existe para la tienda).
     */
    List<Order> findVisibleToStore(UUID restaurantId);

    /**
     * Igual que {@link #findVisibleToStore(UUID)} pero solo con los pedidos en esos estados, del mas
     * nuevo al mas antiguo. Un pedido en Pendiente de pago sigue sin existir para la tienda.
     */
    default List<Order> findVisibleToStore(UUID restaurantId, Collection<OrderStatus> statuses) {
        return findVisibleToStore(restaurantId).stream()
                .filter(order -> statuses.contains(order.getStatus()))
                .toList();
    }

    /**
     * Busca el pedido que ese cliente ya creo con esa llave de idempotencia (reintento de la
     * misma peticion). {@code Optional.empty()} si no existe.
     */
    Optional<Order> findByClientIdAndIdempotencyKey(UUID clientId, String idempotencyKey);

    /**
     * Lista los pedidos hechos por un cliente (id de perfil de cliente, no de usuario).
     */
    List<Order> findByClientId(UUID clientId);

    /** Pedidos en curso (ni Entregado, ni Cancelado, ni Rechazado) hechos por ese cliente. */
    int countActiveByClient(UUID clientId);

    /** Pedidos en curso de ese restaurante (no incluye los que esperan pago). */
    int countActiveByRestaurant(UUID restaurantId);

    /** Pedidos en curso asignados a ese repartidor (no incluye los que esperan pago). */
    int countActiveByDeliveryPerson(UUID deliveryId);

    /** Borra la direccion (dato personal) de todos los pedidos de ese cliente. Idempotente. */
    int anonymizeAddressesByClient(UUID clientId);

    /**
     * Actualiza \u00FAnicamente el estado de un pedido.
     */
    void updateStatus(UUID orderId, OrderStatus status);

    /** Actualiza solo si el estado no cambio desde la lectura. */
    boolean updateStatusIfCurrent(UUID orderId, OrderStatus expected, OrderStatus status);

    /**
     * Confirma el pago de un pedido: pasa de Pendiente de pago a Nuevo pedido, sin aceptar por la tienda.
     * La espera de repartidor NO corre aqui: empieza cuando el pedido queda listo para retiro
     * ({@link #markReadyForPickup}). {@code false} si el pedido ya no estaba pendiente.
     */
    default boolean confirmPayment(UUID orderId) {
        return updateStatusIfCurrent(orderId, OrderStatus.PENDIENTE_PAGO, OrderStatus.NUEVO_PEDIDO);
    }

    /**
     * La tienda deja el pedido listo para retiro: cambia de estado y, en la misma sentencia, fija hasta cuando
     * se espera un repartidor (F7). Conserva la hora en que la tienda tomo el pedido (si no hay, usa {@code now}).
     * {@code false} si el pedido ya no estaba en {@code expected}.
     */
    default boolean markReadyForPickup(UUID orderId, OrderStatus expected, OffsetDateTime now,
                                       OffsetDateTime courierDueAt) {
        return updateStatusIfCurrent(orderId, expected, OrderStatus.LISTO_PARA_RETIRO);
    }

    /**
     * Busca un pedido bloqueando su fila hasta el fin de la transaccion en curso. Se usa al
     * verificar el codigo de entrega para que intentos simultaneos se procesen de a uno.
     */
    Optional<Order> findByIdForUpdate(UUID id);

    /**
     * La tienda acepta el pedido: pasa de {@code expected} a {@code status} y, en la misma sentencia, queda
     * registrado cuando lo acepto y hasta cuando se espera un repartidor (F7). {@code false} si el pedido
     * ya no estaba en {@code expected}.
     */
    default boolean acceptByStore(UUID orderId, OrderStatus expected, OrderStatus status,
                                  OffsetDateTime acceptedAt, OffsetDateTime courierDueAt) {
        return updateStatusIfCurrent(orderId, expected, status);
    }

    /** Pedidos en Pendiente de pago cuyo plazo para pagar ya vencio. */
    default List<Order> findPaymentOverdue(OffsetDateTime now, int limit) {
        return List.of();
    }

    /** Pedidos aceptados por la tienda, sin repartidor, cuya espera de repartidor ya vencio. */
    default List<Order> findCourierWaitOverdue(OffsetDateTime now, int limit) {
        return List.of();
    }

    /**
     * Returns all orders (including items) for a restaurant created within {@code [from, to]}
     * ordered newest first.
     */
    List<Order> findByRestaurantAndCreatedAtBetween(
            UUID restaurantId, OffsetDateTime from, OffsetDateTime to);

    /**
     * Returns order headers only (without loading {@code order_items}) for a restaurant created
     * within {@code [from, to]} ordered newest first.
     */
    List<Order> findHeadersByRestaurantAndCreatedAtBetween(
            UUID restaurantId, OffsetDateTime from, OffsetDateTime to);

    /**
     * Returns the subset of {@code clientIds} that placed at least one order at the restaurant
     * strictly before {@code before}.
     */
    java.util.Set<UUID> findClientIdsOrderedBefore(
            UUID restaurantId, OffsetDateTime before, Collection<UUID> clientIds);

    /**
     * Cancela un pedido que nadie atendio solo si sigue en {@code expected} y sin repartidor, dejando el
     * motivo y la hora (F7). Una sola sentencia condicional: no pisa una aceptacion ni un repartidor que
     * toma el pedido en ese mismo instante.
     */
    default boolean cancelUnattended(UUID orderId, OrderStatus expected, CancellationReason reason, OffsetDateTime now) {
        return false;
    }

    /** Un repartidor libero el pedido: se vuelve a esperar uno desde {@code courierDueAt}. */
    default void resetCourierDeadline(UUID orderId, OffsetDateTime courierDueAt) {
    }

    /**
     * Persiste el estado del codigo de entrega del pedido (version, intentos fallidos y
     * fecha de verificacion). No toca ningun otro campo.
     */
    void updateDeliveryCodeState(Order order);

    /**
     * Registra un intento de entrega con codigo en la bitacora de auditoria. Nunca recibe
     * ni guarda el codigo ingresado.
     */
    void recordDeliveryCodeAttempt(UUID orderId, UUID deliveryId, int codeVersion, boolean success);

    /**
     * Asigna el repartidor a m\u00FAltiples pedidos a la vez. NO modifica el estado de los
     * pedidos: cada uno conserva el suyo (PR-orders-claim, spec FR-3).
     *
     * @param orderIds   IDs de los pedidos a actualizar
     * @param deliveryId ID del repartidor que toma los pedidos
     * @return n\u00FAmero de pedidos actualizados exitosamente
     */
    int claimOrders(List<UUID> orderIds, UUID deliveryId);

    /**
     * Cuenta los pedidos activos de un repartidor: asignados a \u00E9l y a\u00FAn no entregados
     * (LISTO_PARA_RETIRO, RETIRADO o EN_CAMINO legacy). LISTO_PARA_RETIRO cuenta porque el
     * claim ya no muta el estado: un pedido tomado y no retirado sigue en ese estado.
     */
    int countActiveOrdersByDelivery(UUID deliveryId);

    /**
     * Identifica que todos los pedidos indicados existen y no han sido tomados.
     *
     * @return la lista completa si son v\u00E1lidos
     */
    List<Order> findByIdsForClaim(List<UUID> orderIds);

    /**
     * Pedidos de un restaurante disponibles para que un repartidor los tome
     * (PR-orders-available, spec FR-2): en LISTO_PARA_RETIRO y sin repartidor asignado
     * (el claim no muta el estado, así que un pedido tomado sigue en LISTO_PARA_RETIRO).
     * Orden FIFO por fecha de creación.
     *
     * @param limit máximo de pedidos a devolver
     */
    List<Order> findAvailableForDelivery(UUID restaurantId, int limit);

    /**
     * Pedidos de un restaurante en alguno de los estados dados, creados entre {@code from}
     * y {@code to} (ambos inclusive), con sus items (PR-orders-metrics, tasks T-23).
     */
    List<Order> findByRestaurantAndStatusAndCreatedAtBetween(
            UUID restaurantId, Collection<OrderStatus> statuses, OffsetDateTime from, OffsetDateTime to);

    /**
     * Busca varios pedidos por su ID (para uso interno y futuro endpoint interno).
     *
     * @return los pedidos existentes (ordenes inexistentes se omiten)
     */
    List<Order> findByIds(List<UUID> orderIds);

    /** Guarda por que la tienda rechazo el pedido. */
    default void recordRejectionReason(UUID orderId, CancellationReason reason, String text, OffsetDateTime now) {
    }

    /**
     * Guarda por que se cancelo un pedido que no fue rechazo de la tienda (anulacion del repartidor,
     * codigos de entrega agotados) y cuando, para que el cliente lo vea en el detalle.
     */
    default void recordCancellationReason(UUID orderId, CancellationReason reason, String text, OffsetDateTime now) {
        recordRejectionReason(orderId, reason, text, now);
    }

    /** Fija hasta cuando la tienda debe aceptar un pedido ya pagado. */
    default void startStoreResponseWindow(UUID orderId, OffsetDateTime dueAt) {
    }

    /** Pedidos en "Nuevo pedido" cuyo plazo de respuesta de la tienda ya vencio. */
    default List<Order> findStoreResponseOverdue(OffsetDateTime now, int limit) {
        return List.of();
    }

    /**
     * Cancela solo si la tienda aun no respondio. A diferencia de {@link #cancelUnattended}, no importa si un
     * repartidor ya lo tomo: la ruta se cierra despues.
     */
    default boolean cancelStoreTimeout(UUID orderId, OrderStatus expected, CancellationReason reason,
                                       OffsetDateTime now) {
        return updateStatusIfCurrent(orderId, expected, OrderStatus.CANCELADO);
    }
}
