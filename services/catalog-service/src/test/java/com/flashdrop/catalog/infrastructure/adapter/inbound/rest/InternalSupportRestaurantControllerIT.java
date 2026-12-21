package com.flashdrop.catalog.infrastructure.adapter.inbound.rest;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.hamcrest.Matchers.hasSize;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "INTERNAL_API_KEY=dev-key")
@AutoConfigureMockMvc
@ActiveProfiles("local")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class InternalSupportRestaurantControllerIT {
    private static final String ROOT = "/api/internal/support/restaurants";
    @Autowired private MockMvc mvc;
    @MockitoBean private Clock clock;

    private MockHttpServletRequestBuilder action(String path) {
        return post(path).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Operacion normal restablecida\"}");
    }

    @BeforeEach
    void time() {
        when(clock.getZone()).thenReturn(ZoneId.of("America/Santiago"));
        when(clock.instant()).thenReturn(Instant.parse("2026-11-02T15:00:00Z"));
    }

    @Test
    void endpoints_withoutInternalKey_rejectEvenJwt() throws Exception {
        mvc.perform(get(ROOT)).andExpect(status().isForbidden());
        mvc.perform(get(ROOT).header("X-Internal-Api-Key", "wrong")).andExpect(status().isForbidden());
        mvc.perform(get(ROOT).with(jwt().jwt(j -> j.subject("1")))).andExpect(status().isForbidden());
        mvc.perform(post(ROOT + "/1/resume").header("X-Support-Actor", "agent@example.test")).andExpect(status().isForbidden());
    }

    @Test
    void pause_ownerGetsReasonPublicAndOrdersSeeClosedAndExpiryResumes() throws Exception {
        mvc.perform(action(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incidente de operacion QA\",\"duration\":\"ONE_HOUR\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAUSADO"))
                .andExpect(jsonPath("$.pausedUntil").value("2026-11-02T13:00:00-03:00"))
                .andExpect(jsonPath("$.pauseHistory", hasSize(1)))
                .andExpect(jsonPath("$.pauseHistory[0].occurredAt").value("2026-11-02T12:00:00-03:00"))
                .andExpect(jsonPath("$.pauseHistory[0].pausedUntil").value("2026-11-02T13:00:00-03:00"))
                .andExpect(jsonPath("$.pauseHistory[0].actor").value("agent@example.test"))
                .andExpect(jsonPath("$.userId").doesNotExist()).andExpect(jsonPath("$.merchantId").doesNotExist());
        mvc.perform(get("/api/internal/restaurants/1").header("X-Internal-Api-Key", "dev-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.open").value(false));
        mvc.perform(get("/catalog/restaurants"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].pauseReason").doesNotExist());
        mvc.perform(put("/api/catalog/my/restaurant/open-status")
                        .with(jwt().jwt(j -> j.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_Restaurante")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"acceptingOrders\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.acceptingOrders").value(true))
                .andExpect(jsonPath("$.pausedUntil").value("2026-11-02T13:00:00-03:00"))
                .andExpect(jsonPath("$.pauseReason").value("Incidente de operacion QA"))
                .andExpect(jsonPath("$.pauseHistory").doesNotExist()).andExpect(jsonPath("$.actor").doesNotExist());
        when(clock.instant()).thenReturn(Instant.parse("2026-11-02T16:00:00Z"));
        mvc.perform(get(ROOT + "/1").header("X-Internal-Api-Key", "dev-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ABIERTO"))
                .andExpect(jsonPath("$.pauseReason").isEmpty()).andExpect(jsonPath("$.pauseHistory", hasSize(1)));
    }

    @Test
    void resume_isAuditedAndConflictsDoNotAddHistory() throws Exception {
        mvc.perform(action(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incidente de operacion QA\",\"duration\":\"INDEFINITE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pausedUntil").isEmpty());
        mvc.perform(action(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incidente de operacion QA\",\"duration\":\"ONE_HOUR\"}"))
                .andExpect(status().isConflict());
        mvc.perform(action(ROOT + "/1/resume").header("X-Internal-Api-Key", "dev-key").header("X-Support-Actor", "other@example.test"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ABIERTO"))
                .andExpect(jsonPath("$.pauseHistory", hasSize(2))).andExpect(jsonPath("$.pauseHistory[0].action").value("RESUME"));
        mvc.perform(action(ROOT + "/1/resume").header("X-Internal-Api-Key", "dev-key").header("X-Support-Actor", "other@example.test"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.currentState.status").value("ABIERTO"));
    }

    @Test
    void requests_validatePaginationActorBodyAndMissingStore() throws Exception {
        mvc.perform(get(ROOT + "?q=flash&page=0&size=1").header("X-Internal-Api-Key", "dev-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(ROOT + "?page=-1").header("X-Internal-Api-Key", "dev-key")).andExpect(status().isBadRequest());
        mvc.perform(get(ROOT + "?size=51").header("X-Internal-Api-Key", "dev-key")).andExpect(status().isBadRequest());
        mvc.perform(get(ROOT + "/999").header("X-Internal-Api-Key", "dev-key")).andExpect(status().isNotFound());
        mvc.perform(action(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(action(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incidente de operacion QA\",\"duration\":\"UNTIL_CLOSE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void idempotency_missingKeyIsInvalidAndDuplicateRequestProducesOneEvent() throws Exception {
        String body = "{\"reason\":\"Incidente de operacion QA\",\"duration\":\"ONE_HOUR\"}";
        mvc.perform(post(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").header("Idempotency-Key", "k".repeat(129))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        String key = "portal-pause-1";
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(ROOT + "/1/pause").header("X-Internal-Api-Key", "dev-key")
                            .header("X-Support-Actor", "agent@example.test").header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.pauseHistory", hasSize(1)));
        }
        mvc.perform(post(ROOT + "/1/resume").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Operacion normal restablecida\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.currentState.status").value("PAUSADO"));
        mvc.perform(post(ROOT + "/999/pause").header("X-Internal-Api-Key", "dev-key")
                        .header("X-Support-Actor", "agent@example.test").header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("RESTAURANT_PAUSE_CONFLICT"))
                .andExpect(jsonPath("$.currentState").isEmpty());
    }
}
