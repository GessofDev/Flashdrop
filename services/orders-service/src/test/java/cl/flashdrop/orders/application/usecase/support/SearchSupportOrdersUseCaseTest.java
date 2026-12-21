package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.OrderStatus;
import cl.flashdrop.orders.domain.model.RestaurantInfo;
import cl.flashdrop.orders.domain.model.UserInfo;
import cl.flashdrop.orders.domain.model.support.SupportOrderRow;
import cl.flashdrop.orders.domain.port.CatalogPort;
import cl.flashdrop.orders.domain.port.ClientPort;
import cl.flashdrop.orders.domain.port.SupportOrderSearchPort;
import cl.flashdrop.orders.domain.port.UserPort;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.exception.ExternalServiceException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SearchSupportOrdersUseCaseTest {

    private static final OffsetDateTime T = OffsetDateTime.parse("2026-12-11T15:00:00Z");

    private final SupportOrderSearchPort search = mock(SupportOrderSearchPort.class);
    private final ClientPort clients = mock(ClientPort.class);
    private final UserPort users = mock(UserPort.class);
    private final CatalogPort catalog = mock(CatalogPort.class);
    private final SearchSupportOrdersUseCase useCase = new SearchSupportOrdersUseCase(search, clients, users, catalog);

    private static SearchSupportOrdersUseCase.Criteria criteria(String q) {
        return new SearchSupportOrdersUseCase.Criteria(q, null, null, null, null, null, 0, 20);
    }

    private static SupportOrderRow row(long id, long restaurant, long client) {
        return new SupportOrderRow(IdConverter.toUuid(id), OrderStatus.CANCELADO, T, IdConverter.toUuid(restaurant),
                IdConverter.toUuid(client), "Ñuñoa", IdConverter.toUuid(3), new BigDecimal("14000"),
                "ANULADO_TRAS_RETIRO", "Accidente");
    }

    private void pageOf(SupportOrderRow... rows) {
        when(search.search(any(), anyInt(), anyInt())).thenReturn(new SupportOrderSearchPort.Page(List.of(rows), rows.length));
    }

    private SupportOrderSearchPort.Filter lastFilter() {
        ArgumentCaptor<SupportOrderSearchPort.Filter> captor = ArgumentCaptor.forClass(SupportOrderSearchPort.Filter.class);
        verify(search).search(captor.capture(), anyInt(), anyInt());
        return captor.getValue();
    }

    // ------------------------------------------------------------------ validacion

    private void assertInvalid(SearchSupportOrdersUseCase.Criteria c) {
        assertThrows(TicketValidationException.class, () -> useCase.execute(c));
        verifyNoInteractions(search, users, catalog);
    }

    @Test
    void tamanoYPaginaFueraDeRango_son400() {
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, null, null, 0, 0));
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, null, null, 0, 51));
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, null, null, -1, 20));
    }

    @Test
    void estadoInexistente_fromPosteriorATo_yIdsNoPositivos_son400() {
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, "Perdido", null, null, null, null, 0, 20));
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, T.plusDays(1), T, null, null, 0, 20));
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, 0L, null, 0, 20));
        assertInvalid(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, null, -3L, 0, 20));
    }

    @Test
    void textoDeUnCaracter_demasiadoLargoOConControl_es400() {
        assertInvalid(criteria("a"));
        assertInvalid(criteria("x".repeat(61)));
        assertInvalid(criteria("Ana\nPerez"));
    }

    @Test
    void fromIgualATo_noEsError_soloRangoVacio() {
        pageOf();
        assertDoesNotThrow(() -> useCase.execute(new SearchSupportOrdersUseCase.Criteria(null, null, T, T, null, null, 0, 20)));
    }

    // ------------------------------------------------------------------ q

    @Test
    void qConFormatoDeCodigo_buscaPorId_sinLlamarAAuth() {
        pageOf();
        for (String q : new String[]{"FD-41", "fd-41", "41", "  41 "}) {
            clearInvocations(search);
            useCase.execute(criteria(q));
            assertEquals(IdConverter.toUuid(41), lastFilter().orderId(), q);
            assertNull(lastFilter().clientIds());
        }
        verifyNoInteractions(users);
    }

    @Test
    void qSinFormatoDeCodigo_buscaPorNombreDelCliente_yFiltraPorSusPerfiles() {
        UUID userId = IdConverter.toUuid(7);
        UUID clientId = IdConverter.toUuid(70);
        when(users.searchUserIdsByName("Ana", "Cliente", 50)).thenReturn(List.of(userId));
        when(clients.findClientIdsByUserIds(List.of(userId))).thenReturn(List.of(clientId));
        pageOf();

        useCase.execute(criteria("Ana"));

        assertNull(lastFilter().orderId());
        assertEquals(List.of(clientId), List.copyOf(lastFilter().clientIds()));
    }

    @Test
    void nombreSinCoincidencias_devuelvePaginaVacia_sinConsultarPedidos() {
        when(users.searchUserIdsByName(anyString(), anyString(), anyInt())).thenReturn(List.of());

        var result = useCase.execute(criteria("Nadie"));

        assertTrue(result.items().isEmpty());
        assertEquals(0, result.totalElements());
        verifyNoInteractions(search);
    }

    @Test
    void usuariosEncontradosPeroSinPerfilDeCliente_tambienEsVacio() {
        UUID userId = IdConverter.toUuid(7);
        when(users.searchUserIdsByName(anyString(), anyString(), anyInt())).thenReturn(List.of(userId));
        when(clients.findClientIdsByUserIds(anyCollection())).thenReturn(List.of());

        assertTrue(useCase.execute(criteria("Ana")).items().isEmpty());
        verifyNoInteractions(search);
    }

    @Test
    void authCaidoAlBuscarPorNombre_es503_noUnaListaVacia() {
        when(users.searchUserIdsByName(anyString(), anyString(), anyInt()))
                .thenThrow(new ExternalServiceException(HttpStatus.INTERNAL_SERVER_ERROR, "Auth error"));

        ExternalServiceException ex = assertThrows(ExternalServiceException.class, () -> useCase.execute(criteria("Ana")));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verifyNoInteractions(search);
    }

    // ------------------------------------------------------------------ nombres

    @Test
    void losNombresSePidenUnaVezPorPagina_yElClienteSeRecorta() {
        UUID c1 = IdConverter.toUuid(70), c2 = IdConverter.toUuid(71);
        pageOf(row(41, 9, 70), row(42, 9, 71), row(43, 10, 70));
        when(clients.findUserIdsByClientIds(anyCollection())).thenReturn(Map.of(c1, IdConverter.toUuid(7), c2, IdConverter.toUuid(8)));
        when(users.findUsersByIds(anyCollection())).thenReturn(Map.of(
                IdConverter.toUuid(7), UserInfo.builder().firstName("Ana").lastName("Pérez").email("ana@x.cl").phone("+569").build(),
                IdConverter.toUuid(8), UserInfo.builder().firstName("Luis").build()));
        when(catalog.findRestaurantById(IdConverter.toUuid(9))).thenReturn(Optional.of(RestaurantInfo.builder().name("Sushi Prueba").build()));
        when(catalog.findRestaurantById(IdConverter.toUuid(10))).thenReturn(Optional.of(RestaurantInfo.builder().name("Pizza").build()));

        var result = useCase.execute(criteria(null));

        assertEquals(List.of("Ana P.", "Luis", "Ana P."), result.items().stream().map(i -> i.clientName()).toList());
        assertEquals(List.of("Sushi Prueba", "Sushi Prueba", "Pizza"), result.items().stream().map(i -> i.restaurantName()).toList());
        verify(users, times(1)).findUsersByIds(anyCollection());
        verify(catalog, times(1)).findRestaurantById(IdConverter.toUuid(9));
    }

    @Test
    void authCaidoAlPedirNombres_laListaIgualSale_conClientNameNulo() {
        pageOf(row(41, 9, 70));
        when(clients.findUserIdsByClientIds(anyCollection())).thenReturn(Map.of(IdConverter.toUuid(70), IdConverter.toUuid(7)));
        when(users.findUsersByIds(anyCollection())).thenThrow(new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Auth"));

        var result = useCase.execute(criteria(null));

        assertEquals(1, result.items().size());
        assertNull(result.items().get(0).clientName());
    }

    @Test
    void catalogCaido_noSeInsisteConLosDemasComercios() {
        pageOf(row(41, 9, 70), row(42, 10, 70), row(43, 11, 70));
        when(catalog.findRestaurantById(any())).thenThrow(new ExternalServiceException(HttpStatus.SERVICE_UNAVAILABLE, "Catalog"));

        var result = useCase.execute(criteria(null));

        assertEquals(3, result.items().size());
        assertTrue(result.items().stream().allMatch(i -> i.restaurantName() == null));
        verify(catalog, times(1)).findRestaurantById(any());
    }

    @Test
    void clienteAnonimizado_quedaSinNombre() {
        pageOf(row(41, 9, 70));
        when(clients.findUserIdsByClientIds(anyCollection())).thenReturn(Map.of());

        assertNull(useCase.execute(criteria(null)).items().get(0).clientName());
        verifyNoInteractions(users);
    }

    @Test
    void totalDePaginas_seCalculaConElTamano() {
        when(search.search(any(), eq(2), eq(20))).thenReturn(new SupportOrderSearchPort.Page(List.of(), 45));

        var result = useCase.execute(new SearchSupportOrdersUseCase.Criteria(null, null, null, null, null, null, 2, 20));

        assertEquals(3, result.totalPages());
        assertEquals(45, result.totalElements());
    }
}
