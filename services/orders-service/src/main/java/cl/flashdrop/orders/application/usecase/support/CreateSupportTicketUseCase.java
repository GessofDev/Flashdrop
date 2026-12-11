package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.application.service.OrderParticipation;
import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketNotFoundException;
import cl.flashdrop.orders.domain.exception.TicketRateLimitException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Order;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.domain.port.OrderRepositoryPort;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Abre un ticket desde la app. Reglas: el rol sale del JWT; quien reporta debe participar del pedido; un solo
 * ticket activo por persona, pedido y categoria; un limite de tickets por hora; y la misma Idempotency-Key
 * devuelve el mismo ticket.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateSupportTicketUseCase {

    static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;

    public record Command(UUID userId, Set<Role> roles, Role as, UUID orderId, TicketCategory category,
                          String description, String idempotencyKey) {
    }

    /** {@code replayed}: la llave ya habia creado este ticket. */
    public record Result(SupportTicket ticket, boolean replayed) {
    }

    private final SupportTicketRepositoryPort tickets;
    private final OrderRepositoryPort orders;
    private final OrderParticipation participation;
    private final SupportSettings settings;
    private final Clock clock;

    public Result execute(Command command) {
        if (command.category() == null) {
            throw new TicketValidationException("La categoria es obligatoria");
        }
        Role role = resolveRole(command.roles(), command.as());
        String key = normalizeKey(command.idempotencyKey());

        if (key != null) {
            var existing = tickets.findByReporterAndIdempotencyKey(command.userId(), key);
            if (existing.isPresent()) {
                return new Result(existing.get(), true);
            }
        }

        if (command.orderId() != null) {
            Order order = orders.findById(command.orderId())
                    .orElseThrow(() -> new TicketNotFoundException("Pedido no encontrado"));
            if (!participation.participates(order, command.userId(), role)) {
                // 404 y no 403: no se revela que el pedido existe.
                throw new TicketNotFoundException("Pedido no encontrado");
            }
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        SupportTicket ticket = SupportTicket.open(command.orderId(), command.userId(), role, command.category(),
                command.description(), key, now);

        tickets.findActive(command.userId(), command.orderId(), command.category()).ifPresent(active -> {
            throw new TicketConflictException("Ya tienes un reporte abierto por este motivo", active.getId());
        });
        if (tickets.countCreatedSince(command.userId(), now.minus(Duration.ofHours(1))) >= settings.maxTicketsPerHour()) {
            throw new TicketRateLimitException("Llegaste al limite de reportes por hora. Intenta mas tarde.");
        }

        try {
            SupportTicket saved = tickets.save(ticket);
            log.info("Ticket {} abierto: categoria={}, rol={}, pedido={}", saved.code(), saved.getCategory(),
                    role, command.orderId());
            return new Result(saved, false);
        } catch (DataIntegrityViolationException race) {
            // Dos envios a la vez: gano el otro. La transaccion del perdedor ya termino (save es la unidad).
            if (key != null) {
                var winner = tickets.findByReporterAndIdempotencyKey(command.userId(), key);
                if (winner.isPresent()) {
                    return new Result(winner.get(), true);
                }
            }
            var active = tickets.findActive(command.userId(), command.orderId(), command.category());
            if (active.isPresent()) {
                throw new TicketConflictException("Ya tienes un reporte abierto por este motivo", active.get().getId());
            }
            throw race;
        }
    }

    /** El rol con que se reporta: el indicado (si el JWT lo tiene) o el unico rol de reporte del usuario. */
    static Role resolveRole(Set<Role> roles, Role as) {
        Set<Role> safe = roles == null ? Set.of() : roles;
        if (as != null) {
            if (!TicketCategory.isReporter(as) || !safe.contains(as)) {
                throw new TicketValidationException("No puedes reportar como " + as);
            }
            return as;
        }
        var reporterRoles = safe.stream().filter(TicketCategory::isReporter).toList();
        if (reporterRoles.size() == 1) {
            return reporterRoles.get(0);
        }
        if (reporterRoles.isEmpty()) {
            throw new TicketValidationException("Tu cuenta no puede reportar incidencias");
        }
        throw new TicketValidationException("Indica con que rol reportas (as: CLIENTE, REPARTIDOR o RESTAURANTE)");
    }

    private static String normalizeKey(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String key = raw.strip();
        if (key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new TicketValidationException("Idempotency-Key admite hasta " + MAX_IDEMPOTENCY_KEY_LENGTH + " caracteres");
        }
        return key;
    }
}
