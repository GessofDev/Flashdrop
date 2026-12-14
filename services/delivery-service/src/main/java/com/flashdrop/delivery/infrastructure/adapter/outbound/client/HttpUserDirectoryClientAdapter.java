package com.flashdrop.delivery.infrastructure.adapter.outbound.client;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;

/** {@code GET /api/internal/users/{id}/roles} de auth-service. */
@Component
public class HttpUserDirectoryClientAdapter implements UserDirectoryPort {

    private static final Logger log = LoggerFactory.getLogger(HttpUserDirectoryClientAdapter.class);

    private record RoleBody(String name) {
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
}
