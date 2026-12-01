package com.flashdrop.delivery.infrastructure.adapter.inbound.rest;

import com.flashdrop.delivery.application.port.outbound.DeliveryPersonRepository;
import com.flashdrop.delivery.application.port.outbound.RouteRepository;
import com.flashdrop.delivery.application.usecase.GetDeliveryPersonRatingStatsUseCase;
import com.flashdrop.delivery.domain.model.DeliveryPerson;
import com.flashdrop.delivery.domain.valueobjects.RatingSummary;
import com.flashdrop.delivery.domain.valueobjects.VehicleType;
import com.flashdrop.observability.config.ObservabilityAutoConfiguration;
import com.flashdrop.delivery.infrastructure.security.JwksKeyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** QA del comercio: D-04 (cerrar una ruta que no existe) y D-27 (perfil de repartidor por id). */
@WebMvcTest({InternalRoutesController.class, InternalDeliveryPersonsController.class})
@Import(ObservabilityAutoConfiguration.class)
@TestPropertySource(properties = {
        "internal.api.key=test-internal-key",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration,org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration"
})
class CancelWithoutRouteAndPersonByIdTest {

    private static final String KEY_HEADER = "X-Internal-Api-Key";
    private static final String KEY = "test-internal-key";

    @Autowired private MockMvc mockMvc;
    @MockBean private RouteRepository routeRepository;
    @MockBean private DeliveryPersonRepository deliveryPersonRepository;
    @MockBean private GetDeliveryPersonRatingStatsUseCase ratingStats;
    @MockBean private JwksKeyProvider jwksKeyProvider;

    @ParameterizedTest
    @ValueSource(strings = {"Rechazado", "Cancelado"})
    void cerrarUnPedidoSinRutaRespondeExitoSinDatos(String estado) throws Exception {
        when(routeRepository.findByOrderId(9999L)).thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/internal/routes/order/9999/status")
                        .header(KEY_HEADER, KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + estado + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(routeRepository, never()).closeRoute(any(), any());
    }

    /** Avanzar una ruta que no existe sigue siendo un error. */
    @ParameterizedTest
    @ValueSource(strings = {"Entregado", "Retirado"})
    void avanzarUnPedidoSinRutaSigueSiendoError(String estado) throws Exception {
        when(routeRepository.findByOrderId(9999L)).thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/internal/routes/order/9999/status")
                        .header(KEY_HEADER, KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + estado + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void perfilPorIdDevuelveSuUsuario() throws Exception {
        when(ratingStats.executeForUserId(anyString())).thenReturn(RatingSummary.none());
        when(deliveryPersonRepository.findById(9L)).thenReturn(Optional.of(
                new DeliveryPerson(9L, "42", VehicleType.MOTO, Instant.parse("2026-11-30T10:00:00Z"))));

        mockMvc.perform(get("/api/internal/delivery-persons/9").header(KEY_HEADER, KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value("42"));
    }

    @Test
    void perfilPorIdInexistenteDa404() throws Exception {
        when(deliveryPersonRepository.findById(404L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/internal/delivery-persons/404").header(KEY_HEADER, KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void perfilPorIdExigeLaClaveInterna() throws Exception {
        mockMvc.perform(get("/api/internal/delivery-persons/9"))
                .andExpect(status().isUnauthorized());
    }
}
