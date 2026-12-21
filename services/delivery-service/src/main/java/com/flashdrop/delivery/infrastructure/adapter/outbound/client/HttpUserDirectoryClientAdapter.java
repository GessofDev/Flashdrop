package com.flashdrop.delivery.infrastructure.adapter.outbound.client;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.flashdrop.delivery.application.port.outbound.InternalUserSummary;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.application.port.outbound.UserNameSummary;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;

/** {@code GET /api/internal/users/{id}/roles} de auth-service. */
@Component
public class HttpUserDirectoryClientAdapter implements UserDirectoryPort {

    private static final Logger log = LoggerFactory.getLogger(HttpUserDirectoryClientAdapter.class);

    private record RoleBody(String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record UserBody(Long id, String name, String lastName) {
    }

    private record ReasonBody(String reason) {
    }

    private final RestClient restClient;

    public HttpUserDirectoryClientAdapter(@Qualifier("authServiceRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Optional<Set<String>> findRoles(Long userId) {
        try {
            List<RoleBody> roles = restClient.get()
                    .uri("/api/internal/users/{id}/roles", userId)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<RoleBody>>() {
                    });
            if (roles == null) {
                return Optional.of(Set.of());
            }
            return Optional.of(roles.stream()
                    .map(RoleBody::name)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet()));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            log.error("auth-service no pudo verificar el usuario {}: {}", userId, ex.getMessage());
            throw new UserDirectoryUnavailableException(ex);
        }
    }

    @Override
    public Map<Long, UserNameSummary> findUsersByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        String idsParam = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        if (idsParam.isEmpty()) {
            return Map.of();
        }
        try {
            List<UserBody> users = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/internal/users")
                            .queryParam("ids", idsParam)
                            .build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<UserBody>>() {
                    });
            if (users == null || users.isEmpty()) {
                return Map.of();
            }
            return users.stream()
                    .filter(u -> u.id() != null)
                    .collect(Collectors.toMap(
                            UserBody::id,
                            u -> new UserNameSummary(u.id(), u.name(), u.lastName()),
                            (existing, replacement) -> existing
                    ));
        } catch (RestClientException ex) {
            log.error("auth-service no pudo consultar usuarios {}: {}", idsParam, ex.getMessage());
            throw new UserDirectoryUnavailableException(ex);
        }
    }

    @Override
    public List<InternalUserSummary> searchCouriersByName(String query, int limit) {
        if (query == null || query.isBlank() || limit < 1) {
            return List.of();
        }
        try {
            List<UserBody> users = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/internal/users/search")
                            .queryParam("q", query.trim())
                            .queryParam("role", "Repartidor")
                            .queryParam("limit", limit)
                            .build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<UserBody>>() {
                    });
            if (users == null || users.isEmpty()) {
                return List.of();
            }
            return users.stream()
                    .filter(u -> u.id() != null)
                    .map(u -> new InternalUserSummary(u.id(), u.name(), u.lastName()))
                    .toList();
        } catch (HttpClientErrorException.BadRequest ex) {
            log.warn("auth-service rejected courier search query '{}': {}", query, ex.getMessage());
            throw new IllegalArgumentException("Invalid courier search query", ex);
        } catch (RestClientException ex) {
            log.error("auth-service failed searching couriers for query '{}': {}", query, ex.getMessage());
            throw new UserDirectoryUnavailableException(ex);
        }
    }

    @Override
    public void suspendUser(Long userId, String reason, String actor) {
        try {
            restClient.post()
                    .uri("/api/internal/support/users/{userId}/suspend", userId)
                    .header("X-Support-Actor", actor)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReasonBody(reason))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict ex) {
            log.info("auth-service user {} already suspended (409), treating as idempotent", userId);
        } catch (HttpClientErrorException.BadRequest ex) {
            log.warn("auth-service rejected suspend for user {}: {}", userId, ex.getMessage());
            throw new IllegalArgumentException("Invalid suspend request for auth-service", ex);
        } catch (RestClientException ex) {
            log.error("auth-service failed suspending user {}: {}", userId, ex.getMessage());
            throw new UserDirectoryUnavailableException(ex);
        }
    }

    @Override
    public void reactivateUser(Long userId, String reason, String actor) {
        try {
            restClient.post()
                    .uri("/api/internal/support/users/{userId}/reactivate", userId)
                    .header("X-Support-Actor", actor)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReasonBody(reason))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.Conflict ex) {
            log.info("auth-service user {} already active (409), treating as idempotent", userId);
        } catch (HttpClientErrorException.BadRequest ex) {
            log.warn("auth-service rejected reactivate for user {}: {}", userId, ex.getMessage());
            throw new IllegalArgumentException("Invalid reactivate request for auth-service", ex);
        } catch (RestClientException ex) {
            log.error("auth-service failed reactivating user {}: {}", userId, ex.getMessage());
            throw new UserDirectoryUnavailableException(ex);
        }
    }
}
