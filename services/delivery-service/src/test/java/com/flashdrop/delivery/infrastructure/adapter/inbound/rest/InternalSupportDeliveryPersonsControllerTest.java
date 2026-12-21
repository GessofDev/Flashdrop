package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.dto.ActiveBlockInfo;
import com.flashdrop.delivery.application.dto.FailedDeliveryInfo;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonItemResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.usecase.GetSupportDeliveryPersonsUseCase;
import com.flashdrop.delivery.application.usecase.ManageSupportDeliveryPersonBlockUseCase;
import com.flashdrop.delivery.domain.exception.DeliveryPersonActiveRouteConflictException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
import com.flashdrop.delivery.domain.exception.DeliveryPersonStateConflictException;
import com.flashdrop.delivery.domain.exception.UserDirectoryUnavailableException;
import com.flashdrop.delivery.infrastructure.security.JwksKeyProvider;
import com.flashdrop.observability.config.ObservabilityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalSupportDeliveryPersonsController.class)
@Import(ObservabilityAutoConfiguration.class)
@TestPropertySource(properties = {
        "internal.api.key=test-internal-key",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration,org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration"
})
class InternalSupportDeliveryPersonsControllerTest {

    private static final String INTERNAL_KEY_HEADER = "X-Internal-Api-Key";
    private static final String VALID_KEY = "test-internal-key";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GetSupportDeliveryPersonsUseCase getSupportDeliveryPersonsUseCase;

    @MockBean
    private ManageSupportDeliveryPersonBlockUseCase manageSupportDeliveryPersonBlockUseCase;

    @MockBean
    private JwksKeyProvider jwksKeyProvider;

    @Test
    void list_whenMissingApiKey_returns401() throws Exception {
        mockMvc.perform(get("/api/internal/support/delivery-persons")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void list_whenWrongApiKey_returns401() throws Exception {
        mockMvc.perform(get("/api/internal/support/delivery-persons")
                        .header(INTERNAL_KEY_HEADER, "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void list_whenValidKey_returns200WithPage() throws Exception {
        SupportDeliveryPersonItemResponse item = new SupportDeliveryPersonItemResponse(
                1L, "101", "Ana P.", "ACTIVO", 10L, 1L, 555L);
        when(getSupportDeliveryPersonsUseCase.list(null, 0, 20))
                .thenReturn(new SupportDeliveryPersonPageResponse(List.of(item), 0, 20, 1L, 1));

        mockMvc.perform(get("/api/internal/support/delivery-persons")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(1))
                .andExpect(jsonPath("$.data.items[0].nombre").value("Ana P."))
                .andExpect(jsonPath("$.data.items[0].estado").value("ACTIVO"))
                .andExpect(jsonPath("$.data.items[0].entregas30d").value(10))
                .andExpect(jsonPath("$.data.items[0].cancelaciones7d").value(1))
                .andExpect(jsonPath("$.data.items[0].orderId").value(555));
    }

    @Test
    void list_whenPaginationOutOfBounds_returns400() throws Exception {
        when(getSupportDeliveryPersonsUseCase.list(null, -1, 20))
                .thenThrow(new IllegalArgumentException("page must be >= 0"));
        when(getSupportDeliveryPersonsUseCase.list(null, 0, 51))
                .thenThrow(new IllegalArgumentException("size must be between 1 and 50"));

        mockMvc.perform(get("/api/internal/support/delivery-persons")
                        .param("page", "-1")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/internal/support/delivery-persons")
                        .param("size", "51")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getById_whenFound_returns200() throws Exception {
        Instant failedAt = Instant.parse("2026-04-13T18:15:00Z");
        when(getSupportDeliveryPersonsUseCase.getById(1L))
                .thenReturn(new SupportDeliveryPersonDetailResponse(
                        1L, "101", "Ana P.", "ACTIVO", 10L, 1L, null, null,
                        List.of(new FailedDeliveryInfo(401L, failedAt, "Cancelado"))));

        mockMvc.perform(get("/api/internal/support/delivery-persons/1")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.activeBlock").doesNotExist())
                .andExpect(jsonPath("$.data.recentFailedDeliveries[0].orderId").value(401))
                .andExpect(jsonPath("$.data.recentFailedDeliveries[0].motivo").value("Cancelado"));
    }

    @Test
    void getById_whenNotFound_returns404() throws Exception {
        when(getSupportDeliveryPersonsUseCase.getById(999L))
                .thenThrow(new DeliveryPersonNotFoundException(999L));

        mockMvc.perform(get("/api/internal/support/delivery-persons/999")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void block_whenValid_returns200WithActiveBlock() throws Exception {
        Instant blockedAt = Instant.parse("2026-04-15T12:00:00Z");
        SupportDeliveryPersonDetailResponse detail = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 10L, 1L, null,
                new ActiveBlockInfo("Incumplimiento reiterado", blockedAt, "soporte@flashdrop.cl"),
                List.of());
        when(manageSupportDeliveryPersonBlockUseCase.block(
                1L, "soporte@flashdrop.cl", "idem-1", "Incumplimiento reiterado", false))
                .thenReturn(detail);

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incumplimiento reiterado\",\"force\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.estado").value("BLOQUEADO"))
                .andExpect(jsonPath("$.data.activeBlock.reason").value("Incumplimiento reiterado"))
                .andExpect(jsonPath("$.data.activeBlock.actor").value("soporte@flashdrop.cl"));
    }

    @Test
    void block_whenReasonTooShort_returns400() throws Exception {
        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"corto\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void block_whenMissingHeaders_returns400() throws Exception {
        when(manageSupportDeliveryPersonBlockUseCase.block(
                1L, null, null, "Incumplimiento reiterado", false))
                .thenThrow(new IllegalArgumentException("X-Support-Actor header is required"));

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incumplimiento reiterado\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void block_whenAlreadyBlocked_returns409WithCurrentState() throws Exception {
        SupportDeliveryPersonDetailResponse current = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "BLOQUEADO", 10L, 1L, null,
                new ActiveBlockInfo("Motivo previo", Instant.parse("2026-04-14T10:00:00Z"), "otro@flashdrop.cl"),
                List.of());
        when(manageSupportDeliveryPersonBlockUseCase.block(
                1L, "soporte@flashdrop.cl", "idem-2", "Incumplimiento reiterado", false))
                .thenThrow(new DeliveryPersonStateConflictException("Delivery person 1 is already blocked", current));

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incumplimiento reiterado\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.currentState.estado").value("BLOQUEADO"));
    }

    @Test
    void block_whenActiveRouteWithoutForce_returns409WithOrderId() throws Exception {
        when(manageSupportDeliveryPersonBlockUseCase.block(
                1L, "soporte@flashdrop.cl", "idem-3", "Incumplimiento reiterado", false))
                .thenThrow(new DeliveryPersonActiveRouteConflictException(1L, 9001L));

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incumplimiento reiterado\",\"force\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.orderId").value(9001));
    }

    @Test
    void block_whenAuthUnavailable_returns503() throws Exception {
        when(manageSupportDeliveryPersonBlockUseCase.block(
                1L, "soporte@flashdrop.cl", "idem-4", "Incumplimiento reiterado", false))
                .thenThrow(new UserDirectoryUnavailableException(new RuntimeException("timeout")));

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/block")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Incumplimiento reiterado\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void unblock_whenValid_returns200WithNullActiveBlock() throws Exception {
        SupportDeliveryPersonDetailResponse detail = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 10L, 1L, null, null, List.of());
        when(manageSupportDeliveryPersonBlockUseCase.unblock(
                1L, "soporte@flashdrop.cl", "idem-5", "Apelacion revisada y aprobada"))
                .thenReturn(detail);

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/unblock")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Apelacion revisada y aprobada\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.estado").value("ACTIVO"))
                .andExpect(jsonPath("$.data.activeBlock").doesNotExist());
    }

    @Test
    void unblock_whenAlreadyActive_returns409WithCurrentState() throws Exception {
        SupportDeliveryPersonDetailResponse current = new SupportDeliveryPersonDetailResponse(
                1L, "101", "Ana P.", "ACTIVO", 10L, 1L, null, null, List.of());
        when(manageSupportDeliveryPersonBlockUseCase.unblock(
                1L, "soporte@flashdrop.cl", "idem-6", "Apelacion revisada y aprobada"))
                .thenThrow(new DeliveryPersonStateConflictException("Delivery person 1 is already active", current));

        mockMvc.perform(post("/api/internal/support/delivery-persons/1/unblock")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY)
                        .header("X-Support-Actor", "soporte@flashdrop.cl")
                        .header("Idempotency-Key", "idem-6")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Apelacion revisada y aprobada\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.currentState.estado").value("ACTIVO"));
    }
}
