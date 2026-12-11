package cl.flashdrop.orders.domain.model.support;

import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SupportTicketTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-10T12:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ORDER = UUID.randomUUID();
    private static final Duration WINDOW = Duration.ofDays(7);

    private static SupportTicket open() {
        return SupportTicket.open(ORDER, USER, Role.CLIENTE, TicketCategory.PEDIDO_NO_LLEGA,
                "  El pedido figura entregado pero no llego  ", "k1", NOW).toBuilder().id(57L).build();
    }

    @Test
    void open_recortaTexto_yTomaPrioridadDeLaCategoria() {
        SupportTicket t = open();
        assertEquals("El pedido figura entregado pero no llego", t.getDescription());
        assertEquals(TicketStatus.ABIERTO, t.getStatus());
        assertEquals(TicketPriority.ALTA, t.getPriority());
        assertFalse(t.isImmediateRisk());
        assertEquals("SOP-57", t.code());
        assertTrue(t.isOwnedBy(USER));
        assertFalse(t.isOwnedBy(UUID.randomUUID()));
    }

    @Test
    void open_seguridadMarcaRiesgoInmediato_ySinPedido() {
        SupportTicket t = SupportTicket.open(null, USER, Role.REPARTIDOR, TicketCategory.SEGURIDAD,
                "Me siguieron al salir del local", null, NOW);
        assertTrue(t.isImmediateRisk());
        assertEquals(TicketPriority.ALTA, t.getPriority());
    }

    @Test
    void open_categoriaDeOtroRol_esInvalida() {
        assertThrows(TicketValidationException.class, () -> SupportTicket.open(ORDER, USER, Role.CLIENTE,
                TicketCategory.PIN_NO_FUNCIONA, "El codigo no funciona", null, NOW));
    }

    @Test
    void open_categoriaQueExigePedido_sinPedido_esInvalida() {
        assertThrows(TicketValidationException.class, () -> SupportTicket.open(null, USER, Role.CLIENTE,
                TicketCategory.COBRO, "Me cobraron dos veces", null, NOW));
    }

    @Test
    void open_soporteNoReporta() {
        assertThrows(TicketValidationException.class, () -> SupportTicket.open(null, USER, Role.SOPORTE,
                TicketCategory.OTRO, "Texto de prueba largo", null, NOW));
    }

    @ParameterizedTest
    @ValueSource(strings = {"corto", "<script>alert(1)</script>", "texto con \u0007 campana"})
    void open_textoInvalido(String description) {
        assertThrows(TicketValidationException.class, () -> SupportTicket.open(ORDER, USER, Role.CLIENTE,
                TicketCategory.PEDIDO_NO_LLEGA, description, null, NOW));
    }

    @Test
    void soporteResponde_quedaEsperandoUsuario_yUsuarioResponde_vuelveAAtencion() {
        SupportTicket t = open();
        t.onSupportMessage("agente@gessof.cl", NOW.plusMinutes(5));
        assertEquals(TicketStatus.ESPERANDO_USUARIO, t.getStatus());
        assertEquals("agente@gessof.cl", t.getAssignedTo());
        assertEquals(NOW.plusMinutes(5), t.getLastSupportMessageAt());

        t.onUserMessage(NOW.plusMinutes(10), WINDOW);
        assertEquals(TicketStatus.EN_ATENCION, t.getStatus());
        assertEquals(NOW.plusMinutes(10), t.getLastUserMessageAt());
    }

    @Test
    void usuarioReabreDentroDeLaVentana_peroNoDespues() {
        SupportTicket t = open();
        t.applySupportChange(0, TicketStatus.RESUELTO, null, null, "Se reembolso el pedido completo", NOW);
        assertEquals(TicketStatus.RESUELTO, t.getStatus());

        t.onUserMessage(NOW.plusDays(6), WINDOW);
        assertEquals(TicketStatus.EN_ATENCION, t.getStatus());
        assertNull(t.getResolvedAt());
        assertNull(t.getResolutionSummary());

        SupportTicket late = open();
        late.applySupportChange(0, TicketStatus.RESUELTO, null, null, "Se reembolso el pedido completo", NOW);
        assertThrows(TicketConflictException.class, () -> late.onUserMessage(NOW.plusDays(8), WINDOW));
    }

    @Test
    void resolverExigeResumen() {
        SupportTicket t = open();
        assertThrows(TicketValidationException.class,
                () -> t.applySupportChange(0, TicketStatus.RESUELTO, null, null, null, NOW));
    }

    @Test
    void versionDistinta_es409() {
        SupportTicket t = open();
        assertThrows(TicketConflictException.class,
                () -> t.applySupportChange(3, TicketStatus.EN_ATENCION, null, null, null, NOW));
    }

    @Test
    void transicionesInvalidas_son409() {
        SupportTicket t = open();
        assertThrows(TicketConflictException.class,
                () -> t.applySupportChange(0, TicketStatus.ESPERANDO_USUARIO, null, null, null, NOW));
        assertThrows(TicketConflictException.class,
                () -> t.applySupportChange(0, TicketStatus.CERRADO, null, null, null, NOW));
        assertThrows(TicketConflictException.class, () -> t.close(NOW));
    }

    @Test
    void cerrado_esTerminal() {
        SupportTicket t = open();
        t.applySupportChange(0, TicketStatus.RESUELTO, TicketPriority.BAJA, " agente@gessof.cl ",
                "Se reembolso el pedido completo", NOW);
        assertEquals("agente@gessof.cl", t.getAssignedTo());
        assertEquals(TicketPriority.BAJA, t.getPriority());
        t.close(NOW.plusDays(8));
        assertEquals(TicketStatus.CERRADO, t.getStatus());
        assertThrows(TicketConflictException.class, () -> t.onUserMessage(NOW.plusDays(9), WINDOW));
        assertThrows(TicketConflictException.class, () -> t.onSupportMessage("a@b.cl", NOW.plusDays(9)));
        assertThrows(TicketConflictException.class,
                () -> t.applySupportChange(0, TicketStatus.EN_ATENCION, null, null, null, NOW));
    }

    @Test
    void portalPuedeReabrirUnResuelto() {
        SupportTicket t = open();
        t.applySupportChange(0, TicketStatus.RESUELTO, null, null, "Se reembolso el pedido completo", NOW);
        t.applySupportChange(0, TicketStatus.EN_ATENCION, null, null, null, NOW.plusHours(1));
        assertEquals(TicketStatus.EN_ATENCION, t.getStatus());
        assertNull(t.getResolvedAt());
    }

    @Test
    void cadaCategoria_tieneAlMenosUnRolQueReporta() {
        for (TicketCategory c : TicketCategory.values()) {
            assertTrue(c.allows(Role.CLIENTE) || c.allows(Role.REPARTIDOR) || c.allows(Role.RESTAURANTE), c.name());
            assertFalse(c.allows(Role.SOPORTE), c.name());
        }
    }
}
