package cl.flashdrop.orders.infrastructure.adapter.outbound.http;

import cl.flashdrop.orders.domain.model.UserInfo;
import cl.flashdrop.orders.domain.port.UserPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.dto.InternalUserDto;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Cliente HTTP hacia Auth Service (contrato C-4).
 *
 * <p>Orders consume la API interna de Auth para obtener datos de usuario
 * en lugar de consultar directamente la tabla {@code users} de Supabase.</p>
 */
@Component
@RequiredArgsConstructor
public class AuthHttpClientAdapter implements UserPort {

    private static final Logger log = LoggerFactory.getLogger(AuthHttpClientAdapter.class);
    static final String SERVICE = "Auth";

    private final RestClient authInternalRestClient;

    @Override
    public Optional<UserInfo> findUserById(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        long id = IdConverter.toLong(userId);
        log.debug("Consultando usuario interno id={}", id);
        try {
            InternalUserDto dto = authInternalRestClient.get()
                    .uri("/api/internal/users/{id}", id)
                    .retrieve()
                    .body(InternalUserDto.class);
            if (dto == null) {
                return Optional.empty();
            }
            return Optional.of(UserInfo.builder()
                    .fullName(buildFullName(dto.name(), dto.lastName()))
                    .firstName(blankToNull(dto.name()))
                    .lastName(blankToNull(dto.lastName()))
                    .email(dto.email())
                    .phone(dto.phone())
                    .build());
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw InternalHttpSupport.httpError(SERVICE, e);
        } catch (ResourceAccessException e) {
            throw InternalHttpSupport.connectionFailure(SERVICE, e);
        }
    }

    @Override
    public Map<UUID, UserInfo> findUsersByIds(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        String ids = userIds.stream().map(id -> String.valueOf(IdConverter.toLong(id))).distinct()
                .collect(Collectors.joining(","));
        try {
            InternalUserDto[] users = authInternalRestClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/internal/users").queryParam("ids", ids).build())
                    .retrieve()
                    .body(InternalUserDto[].class);
            Map<UUID, UserInfo> byId = new HashMap<>();
            for (InternalUserDto dto : users == null ? new InternalUserDto[0] : users) {
                if (dto.id() == null) {
                    continue;
                }
                byId.put(IdConverter.toUuid(dto.id()), UserInfo.builder()
                        .fullName(buildFullName(dto.name(), dto.lastName()))
                        .firstName(blankToNull(dto.name()))
                        .lastName(blankToNull(dto.lastName()))
                        .email(dto.email())
                        .phone(dto.phone())
                        .build());
            }
            return byId;
        } catch (HttpStatusCodeException e) {
            throw InternalHttpSupport.httpError(SERVICE, e);
        } catch (ResourceAccessException e) {
            throw InternalHttpSupport.connectionFailure(SERVICE, e);
        }
    }

    @Override
    public List<UUID> searchUserIdsByName(String query, String role, int limit) {
        try {
            InternalUserSummaryDto[] found = authInternalRestClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/internal/users/search")
                            .queryParam("q", query).queryParam("role", role).queryParam("limit", limit).build())
                    .retrieve()
                    .body(InternalUserSummaryDto[].class);
            return found == null ? List.of() : java.util.Arrays.stream(found)
                    .filter(user -> user.id() != null).map(user -> IdConverter.toUuid(user.id())).toList();
        } catch (HttpStatusCodeException e) {
            throw InternalHttpSupport.httpError(SERVICE, e);
        } catch (ResourceAccessException e) {
            throw InternalHttpSupport.connectionFailure(SERVICE, e);
        }
    }

    /** Respuesta de {@code GET /api/internal/users/search}: solo id y nombre, sin datos de contacto. */
    private record InternalUserSummaryDto(Long id, String name, String lastName) {
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * Compone el nombre completo a partir de {@code name} y {@code lastName} (contrato
     * C-4 de {@code MIGRATION_PLAN.md}), tolerando que cualquiera de los dos venga
     * {@code null} o en blanco sin dejar el literal {@code "null"} en el resultado.
     */
    private static String buildFullName(String name, String lastName) {
        boolean hasName = name != null && !name.isBlank();
        boolean hasLastName = lastName != null && !lastName.isBlank();
        if (hasName && hasLastName) {
            return name.trim() + " " + lastName.trim();
        }
        if (hasName) {
            return name.trim();
        }
        if (hasLastName) {
            return lastName.trim();
        }
        return null;
    }
}
