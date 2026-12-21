package cl.flashdrop.orders.infrastructure.adapter.outbound.http;

import cl.flashdrop.orders.domain.model.UserInfo;
import cl.flashdrop.orders.infrastructure.adapter.outbound.http.mock.MockAuthServer;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.*;

class AuthHttpClientAdapterTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private AuthHttpClientAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient restClient = RestClient.builder().requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory())
                .baseUrl("http://localhost:" + wireMock.getPort())
                .defaultHeader("X-Internal-Api-Key", "test-internal-key")
                .defaultHeader("Accept", "application/json")
                .build();
        adapter = new AuthHttpClientAdapter(restClient);
    }

    @Test
    void shouldReturnUserInfoWhenUserExists() {
        UUID userId = toUuid(42L);
        MockAuthServer.stubGetUserOk(wireMock, 42L, "Felipe", "Pousa", "felipe@example.com", "+56911111111");

        Optional<UserInfo> result = adapter.findUserById(userId);

        assertTrue(result.isPresent());
        assertEquals("Felipe Pousa", result.get().getFullName());
        assertEquals("Felipe", result.get().getFirstName());
        assertEquals("Pousa", result.get().getLastName());
        assertEquals("felipe@example.com", result.get().getEmail());
        assertEquals("+56911111111", result.get().getPhone());
    }

    @Test
    void shouldComposeFullNameFromNameOnlyWhenLastNameIsNull() {
        UUID userId = toUuid(43L);
        MockAuthServer.stubGetUserOk(wireMock, 43L, "Felipe", null, "felipe@example.com", "+56911111111");

        Optional<UserInfo> result = adapter.findUserById(userId);

        assertTrue(result.isPresent());
        assertEquals("Felipe", result.get().getFullName());
        assertFalse(result.get().getFullName().contains("null"));
    }

    @Test
    void shouldComposeFullNameFromLastNameOnlyWhenNameIsNull() {
        UUID userId = toUuid(44L);
        MockAuthServer.stubGetUserOk(wireMock, 44L, null, "Pousa", "felipe@example.com", "+56911111111");

        Optional<UserInfo> result = adapter.findUserById(userId);

        assertTrue(result.isPresent());
        assertEquals("Pousa", result.get().getFullName());
        assertFalse(result.get().getFullName().contains("null"));
    }

    @Test
    void shouldReturnEmptyWhenUserNotFound() {
        UUID userId = toUuid(999L);
        MockAuthServer.stubGetUserNotFound(wireMock, 999L);

        Optional<UserInfo> result = adapter.findUserById(userId);

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldThrowExternalServiceExceptionOnServerError() {
        UUID userId = toUuid(42L);
        MockAuthServer.stubGetUserServerError(wireMock, 42L);

        var ex = assertThrows(cl.flashdrop.orders.infrastructure.exception.ExternalServiceException.class,
                () -> adapter.findUserById(userId));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, ex.getStatus());
        assertTrue(ex.getMessage().contains("Auth error"));
    }

    @Test
    void shouldReturnEmptyWhenUserIdIsNull() {
        Optional<UserInfo> result = adapter.findUserById(null);
        assertTrue(result.isEmpty());
    }

    @Test
    void shouldThrowExternalServiceExceptionServiceUnavailableWhenServiceDownOrTimeout() {
        // MIGRATION_PLAN.md §10: "servicio dependiente caído o timeout" -> 503
        // SERVICE_UNAVAILABLE (antes 502 BAD_GATEWAY, corregido en la auditoría 2026-09-04).
        RestClient offlineClient = RestClient.builder().requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory())
                .baseUrl("http://localhost:59999")
                .defaultHeader("X-Internal-Api-Key", "test-internal-key")
                .build();
        AuthHttpClientAdapter offlineAdapter = new AuthHttpClientAdapter(offlineClient);

        var ex = assertThrows(cl.flashdrop.orders.infrastructure.exception.ExternalServiceException.class,
                () -> offlineAdapter.findUserById(toUuid(42L)));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertTrue(ex.getMessage().contains("Auth no disponible"));
    }

    @Test
    void findUsersByIds_pideTodosEnUnaLlamada_yOmiteLosQueNoExisten() {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo("/api/internal/users"))
                .withQueryParam("ids", com.github.tomakehurst.wiremock.client.WireMock.equalTo("7,8,9"))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.okJson(
                        "[{\"id\":7,\"name\":\"Ana\",\"lastName\":\"Pérez\",\"email\":\"a@x.cl\",\"phone\":\"+56\"},"
                                + "{\"id\":9,\"name\":\"Luis\",\"lastName\":null,\"email\":null,\"phone\":null}]")));

        var found = adapter.findUsersByIds(java.util.List.of(toUuid(7), toUuid(8), toUuid(9), toUuid(7)));

        assertEquals(2, found.size());
        assertEquals("Ana", found.get(toUuid(7)).getFirstName());
        assertEquals("Pérez", found.get(toUuid(7)).getLastName());
        assertNull(found.get(toUuid(8)));
        assertEquals("Luis", found.get(toUuid(9)).getFullName());
        wireMock.verify(1, com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(
                com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo("/api/internal/users")));
        assertTrue(adapter.findUsersByIds(java.util.List.of()).isEmpty());
    }

    @Test
    void searchUserIdsByName_usaElRolYElLimite_yDevuelveSoloLosIds() {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo("/api/internal/users/search"))
                .withQueryParam("q", com.github.tomakehurst.wiremock.client.WireMock.equalTo("Ana María"))
                .withQueryParam("role", com.github.tomakehurst.wiremock.client.WireMock.equalTo("Cliente"))
                .withQueryParam("limit", com.github.tomakehurst.wiremock.client.WireMock.equalTo("50"))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.okJson(
                        "[{\"id\":7,\"name\":\"Ana\",\"lastName\":\"Pérez\"},{\"id\":8,\"name\":\"Ana\",\"lastName\":\"Soto\"}]")));

        assertEquals(java.util.List.of(toUuid(7), toUuid(8)), adapter.searchUserIdsByName("Ana María", "Cliente", 50));
    }

    @Test
    void searchUserIdsByName_authConError_lanzaYNoDevuelveUnaListaVacia() {
        wireMock.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo("/api/internal/users/search"))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.serverError()));

        var ex = assertThrows(cl.flashdrop.orders.infrastructure.exception.ExternalServiceException.class,
                () -> adapter.searchUserIdsByName("Ana", "Cliente", 50));
        assertTrue(ex.getStatus().is5xxServerError());
    }

    private static UUID toUuid(long id) {
        return new UUID(0L, id);
    }
}
