package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.ClientInfo;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Acceso a la tabla propia {@code client} de Orders (Owners-only table).
 * Enriquece con datos básicos del usuario obtenidos vía Auth (C-4).
 *
 * <p>No accede a tablas externas como {@code users}.</p>
 */
public interface ClientPort {

    /**
     * Resuelve el id de perfil de cliente a partir del id de usuario en Auth.
     * Consulta la tabla {@code client} propia de Orders.
     */
    Optional<UUID> findClientIdByUserId(UUID userId);

    /**
     * Resuelve el id de perfil de cliente del usuario y, si aún no existe, lo crea (primera
     * compra). Seguro ante llamadas simultáneas: {@code user_id} es único y el alta ignora el
     * conflicto, por lo que dos pedidos a la vez terminan con el mismo perfil.
     */
    UUID findOrCreateClientIdByUserId(UUID userId);

    /**
     * Eliminacion de cuenta: borra el vinculo del perfil con el usuario y lo marca con end_date. Idempotente
     * (devuelve false si el usuario ya no tiene perfil).
     */
    boolean anonymizeByUserId(UUID userId);

    /**
     * Obtiene la información completa de un cliente por su id de perfil.
     */
    Optional<ClientInfo> findClientById(UUID clientId);

    /**
     * Usuario (Auth) dueño del perfil de cliente. Vacío si no existe o si el cliente fue
     * anonimizado. Los adaptadores sin esta información pueden dejar el valor por defecto.
     */
    default Optional<UUID> findUserIdByClientId(UUID clientId) {
        return Optional.empty();
    }

    /** Version por lotes de {@link #findUserIdByClientId}: perfil de cliente a usuario. Omite los anonimizados. */
    default Map<UUID, UUID> findUserIdsByClientIds(Collection<UUID> clientIds) {
        return Map.of();
    }

    /** Perfiles de cliente de esos usuarios. El buscador de soporte lo usa para pasar de nombre a pedidos. */
    default List<UUID> findClientIdsByUserIds(Collection<UUID> userIds) {
        return List.of();
    }
}
