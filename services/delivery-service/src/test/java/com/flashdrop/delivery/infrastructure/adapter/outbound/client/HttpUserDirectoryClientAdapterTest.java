package com.flashdrop.delivery.infrastructure.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.flashdrop.delivery.application.port.outbound.InternalUserSummary;
import com.flashdrop.delivery.application.port.outbound.UserNameSummary;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;

/** Contrato HTTP con auth-service: {@code GET /api/internal/users/{id}/roles}. */
class HttpUserDirectoryClientAdapterTest {

    private static final String URL = "http://auth-service:8081/api/internal/users/77/roles";

    private MockRestServiceServer server;
    private HttpUserDirectoryClientAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://auth-service:8081")
                .defaultHeader("X-Internal-Api-Key", "test-internal-key");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new HttpUserDirectoryClientAdapter(builder.build());
    }

    @Test
    void findRoles_returnsTheRoleNames() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Api-Key", "test-internal-key"))
                .andRespond(withSuccess("""
                        [{"id":1,"name":"Cliente"},{"id":3,"name":"Repartidor"}]
                        """, MediaType.APPLICATION_JSON));

        assertThat(adapter.findRoles(77L)).contains(Set.of("Cliente", "Repartidor"));
        server.verify();
    }

    @Test
    void findRoles_whenTheUserDoesNotExist_isEmpty() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(adapter.findRoles(77L)).isEmpty();
    }

    @Test
    void findRoles_whenAuthFails_throwsUnavailable() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> adapter.findRoles(77L)).isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void findRoles_whenTheKeyIsRejected_throwsUnavailable() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> adapter.findRoles(77L)).isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void findUsersByIds_returnsPublicNameFieldsIgnoringPii() {
        server.expect(requestTo("http://auth-service:8081/api/internal/users?ids=1,2"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Api-Key", "test-internal-key"))
                .andRespond(withSuccess("""
                        [
                          {"id":1,"name":"Ana","lastName":"Gomez","email":"ana@example.com","phone":"+56911111111"},
                          {"id":2,"name":"Luis","lastName":null,"email":"luis@example.com","phone":null}
                        ]
                        """, MediaType.APPLICATION_JSON));

        Map<Long, UserNameSummary> result = adapter.findUsersByIds(List.of(1L, 2L, 1L));

        assertThat(result).containsOnlyKeys(1L, 2L);
        assertThat(result.get(1L)).isEqualTo(new UserNameSummary(1L, "Ana", "Gomez"));
        assertThat(result.get(2L)).isEqualTo(new UserNameSummary(2L, "Luis", null));
        server.verify();
    }

    @Test
    void findUsersByIds_whenEmpty_doesNotCallAuthService() {
        assertThat(adapter.findUsersByIds(List.of())).isEmpty();
        server.verify();
    }

    @Test
    void findUsersByIds_whenAuthFails_throwsUnavailable() {
        server.expect(requestTo("http://auth-service:8081/api/internal/users?ids=77"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> adapter.findUsersByIds(List.of(77L)))
                .isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void searchCouriersByName_returnsInternalUserSummariesWithoutPii() {
        server.expect(requestTo("http://auth-service:8081/api/internal/users/search?q=ana&role=Repartidor&limit=50"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Api-Key", "test-internal-key"))
                .andRespond(withSuccess("""
                        [
                          {"id":1,"name":"Ana","lastName":"Perez","email":"ana@example.com","phone":"+56911111111"}
                        ]
                        """, MediaType.APPLICATION_JSON));

        List<InternalUserSummary> result = adapter.searchCouriersByName("ana", 50);

        assertThat(result).containsExactly(new InternalUserSummary(1L, "Ana", "Perez"));
        server.verify();
    }

    @Test
    void searchCouriersByName_whenBlankQuery_doesNotCallAuthService() {
        assertThat(adapter.searchCouriersByName("   ", 50)).isEmpty();
        server.verify();
    }

    @Test
    void searchCouriersByName_whenAuthReturns400_throwsIllegalArgument() {
        server.expect(requestTo("http://auth-service:8081/api/internal/users/search?q=a&role=Repartidor&limit=50"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> adapter.searchCouriersByName("a", 50))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void searchCouriersByName_whenAuthFails_throwsUnavailable() {
        server.expect(requestTo("http://auth-service:8081/api/internal/users/search?q=ana&role=Repartidor&limit=50"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> adapter.searchCouriersByName("ana", 50))
                .isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void suspendUser_sendsPostWithActorHeaderAndReason() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/suspend"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(header("X-Support-Actor", "soporte@flashdrop.cl"))
                .andExpect(content().json("{\"reason\":\"Fraude en entregas\"}"))
                .andRespond(withNoContent());

        assertThatNoException().isThrownBy(() ->
                adapter.suspendUser(77L, "Fraude en entregas", "soporte@flashdrop.cl"));
        server.verify();
    }

    @Test
    void suspendUser_whenAuthReturns409_treatsAsIdempotent() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/suspend"))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatNoException().isThrownBy(() ->
                adapter.suspendUser(77L, "Fraude en entregas", "soporte@flashdrop.cl"));
        server.verify();
    }

    @Test
    void suspendUser_whenAuthReturns400_throwsIllegalArgument() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/suspend"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> adapter.suspendUser(77L, "Fraude en entregas", "soporte@flashdrop.cl"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void suspendUser_whenAuthFails_throwsUnavailable() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/suspend"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> adapter.suspendUser(77L, "Fraude en entregas", "soporte@flashdrop.cl"))
                .isInstanceOf(UserDirectoryUnavailableException.class);
    }

    @Test
    void reactivateUser_sendsPostWithActorHeaderAndReason() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/reactivate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(header("X-Support-Actor", "soporte@flashdrop.cl"))
                .andExpect(content().json("{\"reason\":\"Apelacion aprobada\"}"))
                .andRespond(withNoContent());

        assertThatNoException().isThrownBy(() ->
                adapter.reactivateUser(77L, "Apelacion aprobada", "soporte@flashdrop.cl"));
        server.verify();
    }

    @Test
    void reactivateUser_whenAuthReturns409_treatsAsIdempotent() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/reactivate"))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatNoException().isThrownBy(() ->
                adapter.reactivateUser(77L, "Apelacion aprobada", "soporte@flashdrop.cl"));
        server.verify();
    }

    @Test
    void reactivateUser_whenAuthReturns400_throwsIllegalArgument() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/reactivate"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> adapter.reactivateUser(77L, "Apelacion aprobada", "soporte@flashdrop.cl"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reactivateUser_whenAuthFails_throwsUnavailable() {
        server.expect(requestTo("http://auth-service:8081/api/internal/support/users/77/reactivate"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> adapter.reactivateUser(77L, "Apelacion aprobada", "soporte@flashdrop.cl"))
                .isInstanceOf(UserDirectoryUnavailableException.class);
    }
}
