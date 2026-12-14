package com.flashdrop.delivery.application.port.outbound;

import java.util.Optional;
import java.util.Set;

/** Usuarios de auth-service, que es su dueno. */
public interface UserDirectoryPort {

    /**
     * @return los nombres de rol del usuario, o vacio si no existe
     * @throws com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException
     *         si auth no responde
     */
    Optional<Set<String>> findRoles(Long userId);
}
