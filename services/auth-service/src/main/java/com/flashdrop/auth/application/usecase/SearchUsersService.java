package com.flashdrop.auth.application.usecase;

import com.flashdrop.auth.application.dto.InternalUserSummary;
import com.flashdrop.auth.application.port.inbound.SearchUsersUseCase;
import com.flashdrop.auth.application.port.outbound.RoleRepository;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.domain.exception.InvalidRoleException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.model.Role;

import java.util.List;
import java.util.regex.Pattern;

public class SearchUsersService implements SearchUsersUseCase {

    private static final int MIN_QUERY = 2;
    private static final int MAX_QUERY = 60;
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}]");

    private final UserRepository users;
    private final RoleRepository roles;

    public SearchUsersService(UserRepository users, RoleRepository roles) {
        this.users = users;
        this.roles = roles;
    }

    @Override
    public List<InternalUserSummary> search(String query, String role, Integer limit) {
        // Se valida lo recibido antes de normalizar: si no, un texto enorme de puros espacios
        // o con saltos de línea pasaría por el reemplazo y quedaría como válido.
        String raw = query == null ? "" : query.trim();
        if (raw.length() < MIN_QUERY || raw.length() > MAX_QUERY) {
            throw new InvalidUserException("q debe tener entre " + MIN_QUERY + " y " + MAX_QUERY + " caracteres");
        }
        if (CONTROL.matcher(raw).find()) {
            throw new InvalidUserException("q no puede llevar caracteres de control");
        }
        String text = raw.replaceAll("\\s+", " ");
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw new InvalidUserException("limit debe estar entre 1 y " + MAX_LIMIT);
        }
        String roleName = null;
        if (role != null && !role.isBlank()) {
            roleName = roles.findByName(role.trim())
                    .map(Role::name)
                    .orElseThrow(() -> new InvalidRoleException("Rol desconocido: " + role.trim()));
        }
        return users.searchByName(text, roleName, size).stream()
                .map(match -> new InternalUserSummary(match.id(), match.name(), match.lastName()))
                .toList();
    }
}
