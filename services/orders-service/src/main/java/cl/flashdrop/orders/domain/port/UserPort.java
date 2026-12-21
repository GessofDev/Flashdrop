package cl.flashdrop.orders.domain.port;

import cl.flashdrop.orders.domain.model.UserInfo;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Acceso a datos de usuario expuesto por Auth (C-4).
 *
 * <p>Orders consume esta API interna en lugar de consultar directamente la tabla {@code users}
 * de Supabase.</p>
 */
public interface UserPort {
    Optional<UserInfo> findUserById(UUID userId);

    /** Varios usuarios en una sola llamada. Los que no existen no aparecen en el resultado. */
    default Map<UUID, UserInfo> findUsersByIds(Collection<UUID> userIds) {
        return Map.of();
    }

    /**
     * Ids de los usuarios con ese rol cuyo nombre coincide con {@code query}. Si Auth no responde lanza
     * {@code ExternalServiceException}: nunca devuelve una lista vacia que parezca "sin resultados".
     */
    default List<UUID> searchUserIdsByName(String query, String role, int limit) {
        throw new UnsupportedOperationException("Esta implementacion no busca usuarios por nombre");
    }
}
