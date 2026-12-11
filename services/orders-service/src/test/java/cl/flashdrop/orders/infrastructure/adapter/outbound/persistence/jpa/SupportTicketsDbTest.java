package cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa;

import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportMessage;
import cl.flashdrop.orders.domain.model.support.SupportText;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataSupportMessageRepository;
import cl.flashdrop.orders.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataSupportTicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Migracion V17 y adaptador JPA de soporte contra Postgres real (Flyway). */
class SupportTicketsDbTest extends PostgresIntegrationTestSupport {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-10T12:00:00.123456Z");

    @Autowired
    private SpringDataSupportTicketRepository ticketRepository;
    @Autowired
    private SpringDataSupportMessageRepository messageRepository;

    private JpaSupportTicketRepositoryAdapter adapter;
    private UUID user;

    @BeforeEach
    void setUp() {
        adapter = new JpaSupportTicketRepositoryAdapter(ticketRepository, messageRepository);
        user = IdConverter.toUuid(System.nanoTime() % 1_000_000_000L);
    }

    private SupportTicket open(TicketCategory category, String key, OffsetDateTime at) {
        return SupportTicket.open(null, user, Role.CLIENTE, category, "Descripcion de prueba suficiente", key, at);
    }

    @Test
    void guarda_lee_eIncrementaLaVersion() {
        SupportTicket saved = adapter.save(open(TicketCategory.ACCESO_CUENTA, "k1", NOW));
        assertNotNull(saved.getId());
        assertEquals(0, saved.getVersion());
        assertEquals(TicketStatus.ABIERTO, saved.getStatus());

        SupportTicket locked = adapter.findByIdForUpdate(saved.getId()).orElseThrow();
        locked.onSupportMessage("agente@gessof.cl", NOW.plusMinutes(1));
        SupportTicket updated = adapter.save(locked);
        assertEquals(1, updated.getVersion());
        assertEquals(TicketStatus.ESPERANDO_USUARIO, updated.getStatus());
        assertEquals(saved.getId(), adapter.findByReporterAndIdempotencyKey(user, "k1").orElseThrow().getId());
    }

    @Test
    void mismaLlave_violaElIndiceUnico() {
        adapter.save(open(TicketCategory.ACCESO_CUENTA, "dup", NOW));
        assertThrows(DataIntegrityViolationException.class,
                () -> adapter.save(open(TicketCategory.OTRO, "dup", NOW)));
    }

    @Test
    void cursor_noRepiteNiPierdeConElMismoUpdatedAt() {
        SupportTicket a = adapter.save(open(TicketCategory.ACCESO_CUENTA, null, NOW));
        SupportTicket b = adapter.save(open(TicketCategory.OTRO, null, NOW));
        SupportTicket c = adapter.save(open(TicketCategory.SEGURIDAD, null, NOW.plusSeconds(1)));

        List<Long> first = adapter.findUpdatedAfter(NOW.minusSeconds(1), 0, 1).stream().map(SupportTicket::getId).toList();
        assertEquals(List.of(a.getId()), first);
        List<Long> rest = adapter.findUpdatedAfter(NOW, a.getId(), 10).stream().map(SupportTicket::getId)
                .filter(id -> id.equals(b.getId()) || id.equals(c.getId())).toList();
        assertEquals(List.of(b.getId(), c.getId()), rest);
    }

    @Test
    void mensajes_yAnonimizacionDelTitular() {
        SupportTicket t = adapter.save(open(TicketCategory.ACCESO_CUENTA, null, NOW));
        String author = String.valueOf(IdConverter.toLong(user));
        adapter.addMessage(SupportMessage.fromUser(t.getId(), author, "Mi correo es x@y.cl", NOW));
        adapter.addMessage(SupportMessage.fromSupport(t.getId(), "agente@gessof.cl", "Gracias, revisamos", NOW));
        assertEquals(1, adapter.countUserMessagesSince(t.getId(), NOW.minusMinutes(1)));

        assertEquals(1, adapter.anonymizeByReporter(user, NOW.plusDays(1)));
        assertEquals(SupportText.ANONYMIZED, adapter.findById(t.getId()).orElseThrow().getDescription());
        List<SupportMessage> messages = adapter.findMessages(t.getId());
        assertEquals(SupportText.ANONYMIZED, messages.get(0).body());
        assertEquals("Gracias, revisamos", messages.get(1).body());
    }

    @Test
    void retencion_anonimizaLosCerradosViejos() {
        SupportTicket t = open(TicketCategory.OTRO, null, NOW.minusMonths(30));
        t.applySupportChange(0, TicketStatus.RESUELTO, null, null, "Resuelto hace mucho tiempo", NOW.minusMonths(30));
        t.close(NOW.minusMonths(29));
        SupportTicket saved = adapter.save(t);
        adapter.addMessage(SupportMessage.fromSupport(saved.getId(), "agente@gessof.cl", "Texto viejo", NOW.minusMonths(30)));

        assertTrue(adapter.anonymizeClosedBefore(NOW.minusMonths(24), NOW) >= 1);
        SupportTicket after = adapter.findById(saved.getId()).orElseThrow();
        assertEquals(SupportText.ANONYMIZED, after.getDescription());
        assertNull(after.getResolutionSummary());
        assertEquals(SupportText.ANONYMIZED, adapter.findMessages(saved.getId()).get(0).body());
    }
}
