package com.flashdrop.auth.application.port.inbound;

import com.flashdrop.auth.application.dto.InternalUserSummary;

import java.util.List;

/** Búsqueda de usuarios por nombre para otros servicios (portal de soporte vía delivery y orders). */
public interface SearchUsersUseCase {

    int DEFAULT_LIMIT = 20;
    int MAX_LIMIT = 50;

    /**
     * @param query texto de 2 a 60 caracteres que se busca en "nombre apellido"
     * @param role  nombre del rol (por ejemplo Repartidor o Cliente), o null para no filtrar
     * @param limit de 1 a 50; null usa {@link #DEFAULT_LIMIT}
     */
    List<InternalUserSummary> search(String query, String role, Integer limit);
}
