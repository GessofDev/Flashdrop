package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.CourierProfile;
import cl.flashdrop.orders.domain.model.DeliveryRoute;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida hacia Delivery Service.
 *
 * <p>Orders ya no persiste ni consulta {@code delivery_routes} directamente sobre Supabase.
 * Todas las operaciones de rutas y perfiles de reparto se resuelven vía API interna de
 * delivery-service (contratos C-5, C-6 y C-7).</p>
 */
public interface DeliveryPort {

    /**
     * Obtiene el ID de perfil de repartidor (delivery) asociado a un usuario.
     * Contrato interno: GET /api/internal/delivery-persons?userId={userId} (C-5).
     *
     * @param userId id de usuario en Auth
     * @return el UUID del perfil de repartidor, o vacío si el usuario no es repartidor
     */
    Optional<UUID> findDeliveryIdByUserId(UUID userId);

    /**
     * Igual que {@link #findDeliveryIdByUserId} pero con el estado del repartidor ({@code active}). Lo usa el claim
     * para rechazar a un repartidor bloqueado por soporte.
     */
    default Optional<CourierProfile> findCourierByUserId(UUID userId) {
        return findDeliveryIdByUserId(userId).map(id -> new CourierProfile(id, true));
    }

    /**
     * Obtiene el usuario de Auth de un perfil de repartidor (el camino inverso al anterior).
     * Contrato interno: GET /api/internal/delivery-persons/{deliveryId}.
     */
    default Optional<UUID> findUserIdByDeliveryId(UUID deliveryId) {
        return Optional.empty();
    }

    /**
     * Crea la ruta de entrega para un pedido.
     * Contrato interno: POST /api/internal/routes (C-6).
     */
    void saveRoute(DeliveryRoute route);

    /**
     * Sincroniza el estado de la ruta de un pedido al cambiar el estado del pedido.
     * Contrato interno: PATCH /api/internal/routes/order/{orderId}/status (C-7, resuelto en
     * commit 904464d de delivery-service — ver GAP-01/GAP-01b).
     */
    void updateRouteStatusByOrder(UUID orderId, String status);

    /**
     * Sincroniza el estado de las rutas de varios pedidos tomados en bloque.
     * No existe variante bulk en Delivery: internamente hace una llamada
     * PATCH /api/internal/routes/order/{orderId}/status por cada orderId (C-7).
     */
    void updateRouteStatus(List<UUID> orderIds, String status);

    /**
     * Libera la ruta asociada a un pedido en Delivery Service condicionado al repartidor esperado.
     * Contrato interno: POST /api/internal/routes/order/{orderId}/release.
     */
    void releaseRoute(UUID orderId, UUID expectedDeliveryId);

    /**
     * Cierra la ruta en Delivery Service con un estado terminal (Cancelado o Rechazado).
     * Llama a PATCH /api/internal/routes/order/{orderId}/status con validación estricta y reintentos idempotentes.
     *
     * @param orderId UUID del pedido
     * @param targetStatus Estado final ("Cancelado" o "Rechazado")
     */
    void closeRoute(UUID orderId, String targetStatus);

    /**
     * Consulta la ruta de entrega asociada a un pedido en Delivery Service.
     * Contrato interno: GET /api/internal/routes/order/{orderId}.
     */
    default Optional<DeliveryRoute> findRouteByOrderId(UUID orderId) {
        return Optional.empty();
    }

    /** Eliminacion de cuenta de un cliente: Delivery borra la direccion de entrega de las rutas de esos pedidos. */
    int anonymizeClientRoutes(List<UUID> orderIds);
}
