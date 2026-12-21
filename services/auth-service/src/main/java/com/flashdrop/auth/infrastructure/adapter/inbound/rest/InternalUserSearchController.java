package com.flashdrop.auth.infrastructure.adapter.inbound.rest;

import com.flashdrop.auth.application.dto.InternalUserSummary;
import com.flashdrop.auth.application.port.inbound.SearchUsersUseCase;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GET /api/internal/users/search?q=&role=&limit=: búsqueda por nombre para el portal de soporte.
 * delivery-service la usa con role=Repartidor y orders-service con role=Cliente. Devuelve solo
 * id, nombre y apellido; el correo y el teléfono no salen por aquí.
 */
@RestController
@RequestMapping("/api/internal/users")
public class InternalUserSearchController {

    private final SearchUsersUseCase searchUsers;

    public InternalUserSearchController(SearchUsersUseCase searchUsers) {
        this.searchUsers = searchUsers;
    }

    @GetMapping("/search")
    public List<InternalUserSummary> search(@RequestParam(required = false) String q,
                                            @RequestParam(required = false) String role,
                                            @RequestParam(required = false) Integer limit) {
        return searchUsers.search(q, role, limit);
    }
}
