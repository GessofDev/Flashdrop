package com.flashdrop.delivery.infrastructure.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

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
}
