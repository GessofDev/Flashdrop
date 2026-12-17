package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.dto.SupportDeliveryPersonDetailResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonItemResponse;
import com.flashdrop.delivery.application.dto.SupportDeliveryPersonPageResponse;
import com.flashdrop.delivery.application.usecase.GetSupportDeliveryPersonsUseCase;
import com.flashdrop.delivery.domain.exception.DeliveryPersonNotFoundException;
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

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
        when(getSupportDeliveryPersonsUseCase.getById(1L))
                .thenReturn(new SupportDeliveryPersonDetailResponse(
                        1L, "101", "Ana P.", "ACTIVO", 10L, 1L, null, null));

        mockMvc.perform(get("/api/internal/support/delivery-persons/1")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.activeBlock").doesNotExist());
    }

    @Test
    void getById_whenNotFound_returns404() throws Exception {
        when(getSupportDeliveryPersonsUseCase.getById(999L))
                .thenThrow(new DeliveryPersonNotFoundException(999L));

        mockMvc.perform(get("/api/internal/support/delivery-persons/999")
                        .header(INTERNAL_KEY_HEADER, VALID_KEY))
                .andExpect(status().isNotFound());
    }
}
