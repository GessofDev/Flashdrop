package com.flashdrop.auth.infrastructure.adapter.inbound.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashdrop.auth.application.dto.InternalUserSummary;
import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.inbound.AccountSuspensionUseCase;
import com.flashdrop.auth.application.port.inbound.SearchUsersUseCase;
import com.flashdrop.auth.domain.exception.AccountSuspensionConflictException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.exception.UserNotFoundException;
import com.flashdrop.auth.infrastructure.config.InternalApiKeyFilter;
import com.flashdrop.auth.infrastructure.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class InternalSupportUserControllerTest {

    private static final String API_KEY = "test-internal-key";
    private static final String MOTIVO = "Tres entregas fallidas sin justificar esta semana";

    private final AccountSuspensionUseCase suspensions = mock(AccountSuspensionUseCase.class);
    private final SearchUsersUseCase search = mock(SearchUsersUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = standaloneSetup(new InternalSupportUserController(suspensions), new InternalUserSearchController(search))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalApiKeyFilter(API_KEY, new ObjectMapper()))
                .build();
    }

    @Test
    void suspend_validRequest_passesReasonAndActorAndReturnsStatus() throws Exception {
        when(suspensions.suspend(eq(42L), eq(MOTIVO), eq("sup@gessof.cl"), any()))
                .thenReturn(new SuspensionStatus(42L, true, Instant.parse("2026-12-18T15:00:00Z"), MOTIVO, "sup@gessof.cl"));

        mvc.perform(post("/api/internal/support/users/42/suspend")
                        .header("X-Internal-Api-Key", API_KEY)
                        .header("X-Support-Actor", "sup@gessof.cl")
                        .contentType("application/json")
                        .content("{\"reason\":\"" + MOTIVO + "\",\"extra\":\"se ignora\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(42))
                .andExpect(jsonPath("$.suspended").value(true))
                .andExpect(jsonPath("$.reason").value(MOTIVO))
                .andExpect(jsonPath("$.actor").value("sup@gessof.cl"));
    }

    @Test
    void suspend_missingInternalKey_returnsForbidden() throws Exception {
        mvc.perform(post("/api/internal/support/users/42/suspend")
                        .contentType("application/json")
                        .content("{\"reason\":\"" + MOTIVO + "\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(suspensions);
    }

    @Test
    void suspensionEndpoints_domainErrors_useInternalErrorFormat() throws Exception {
        when(suspensions.suspend(eq(42L), any(), any(), any())).thenThrow(AccountSuspensionConflictException.alreadySuspended());
        mvc.perform(post("/api/internal/support/users/42/suspend")
                        .header("X-Internal-Api-Key", API_KEY)
                        .header("X-Support-Actor", "sup@gessof.cl")
                        .contentType("application/json")
                        .content("{\"reason\":\"" + MOTIVO + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("ACCOUNT_ALREADY_SUSPENDED"));

        when(suspensions.reactivate(eq(42L), any(), isNull(), any())).thenThrow(new InvalidUserException("X-Support-Actor debe ser el correo"));
        mvc.perform(post("/api/internal/support/users/42/reactivate")
                        .header("X-Internal-Api-Key", API_KEY)
                        .contentType("application/json")
                        .content("{\"reason\":\"" + MOTIVO + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        when(suspensions.status(7L)).thenThrow(new UserNotFoundException("User not found with id: 7"));
        mvc.perform(get("/api/internal/support/users/7/suspension").header("X-Internal-Api-Key", API_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/internal/support/users/42/suspend")
                        .header("X-Internal-Api-Key", API_KEY)
                        .contentType("application/json")
                        .content("no es json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void search_validQuery_returnsOnlyIdNameAndLastName() throws Exception {
        when(search.search("pedro", "Repartidor", 10)).thenReturn(List.of(new InternalUserSummary(8L, "Pedro", "Soto")));

        mvc.perform(get("/api/internal/users/search").param("q", "pedro").param("role", "Repartidor").param("limit", "10")
                        .header("X-Internal-Api-Key", API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(8))
                .andExpect(jsonPath("$[0].name").value("Pedro"))
                .andExpect(jsonPath("$[0].lastName").value("Soto"))
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].phone").doesNotExist());

        mvc.perform(get("/api/internal/users/search").param("q", "pedro").param("limit", "abc")
                        .header("X-Internal-Api-Key", API_KEY))
                .andExpect(status().isBadRequest());
    }
}
