package cl.flashdrop.orders.domain.model.support;

import cl.flashdrop.orders.domain.exception.TicketConflictException;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.Role;
import lombok.Builder;
import lombok.Getter;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Incidencia reportada desde la app y atendida desde el portal de soporte.
 *
 * <p>Estados: ABIERTO → EN_ATENCION ↔ ESPERANDO_USUARIO → RESUELTO → CERRADO. El usuario puede reabrir un
 * ticket RESUELTO respondiendo dentro de la ventana de reapertura; despues se cierra solo. Cualquier otra
 * transicion es {@link TicketConflictException} (409).</p>
 */
@Getter
@Builder(toBuilder = true)
public class SupportTicket {

    public static final String CODE_PREFIX = "SOP-";

    private final Long id;
    private final UUID orderId;
    private final UUID reporterUserId;
    private final Role reporterRole;
    private final TicketCategory category;
    private String description;
    private TicketStatus status;
    private TicketPriority priority;
    private final boolean immediateRisk;
    private String assignedTo;
    private String resolutionSummary;
    private final String idempotencyKey;
    private OffsetDateTime lastUserMessageAt;
    private OffsetDateTime lastSupportMessageAt;
    private final OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private OffsetDateTime resolvedAt;
    private OffsetDateTime closedAt;
    /** Bloqueo optimista: el portal manda la version que vio y el adaptador la incrementa al guardar. */
    private final long version;

    /** Abre un ticket. La pertenencia al pedido y los limites se validan en el caso de uso. */
    public static SupportTicket open(UUID orderId, UUID reporterUserId, Role reporterRole, TicketCategory category,
                                     String description, String idempotencyKey, OffsetDateTime now) {
        if (reporterUserId == null || reporterRole == null || category == null) {
            throw new TicketValidationException("El ticket requiere quien reporta, su rol y la categoria");
        }
        if (!TicketCategory.isReporter(reporterRole)) {
            throw new TicketValidationException("Solo clientes, repartidores y locales reportan incidencias");
        }
        if (!category.allows(reporterRole)) {
            throw new TicketValidationException("La categoria " + category + " no corresponde al rol " + reporterRole);
        }
        if (category.requiresOrder() && orderId == null) {
            throw new TicketValidationException("La categoria " + category + " requiere un pedido");
        }
        return SupportTicket.builder()
                .orderId(orderId)
                .reporterUserId(reporterUserId)
                .reporterRole(reporterRole)
                .category(category)
                .description(SupportText.require(description, "La descripcion", SupportText.DESCRIPTION_MIN,
                        SupportText.MAX))
                .status(TicketStatus.ABIERTO)
                .priority(category.defaultPriority())
                .immediateRisk(category.immediateRisk())
                .idempotencyKey(idempotencyKey)
                .createdAt(now)
                .updatedAt(now)
                .version(0)
                .build();
    }

    /** Codigo visible para el usuario y el portal. No se guarda: se calcula desde el id. */
    public String code() {
        return id == null ? null : CODE_PREFIX + id;
    }

    public boolean isOwnedBy(UUID userId) {
        return userId != null && userId.equals(reporterUserId);
    }

    // ------------------------------------------------------------------ mensajes

    /**
     * El usuario responde. Si esperabamos su respuesta vuelve a atencion; si estaba resuelto dentro de la ventana,
     * se reabre (apelacion). Un ticket cerrado, o resuelto hace mas tiempo, exige crear uno nuevo.
     */
    public void onUserMessage(OffsetDateTime now, Duration reopenWindow) {
        switch (status) {
            case CERRADO -> throw new TicketConflictException("El reporte esta cerrado. Crea un reporte nuevo.");
            case RESUELTO -> {
                if (resolvedAt == null || resolvedAt.plus(reopenWindow).isBefore(now)) {
                    throw new TicketConflictException("El plazo para responder este reporte vencio. Crea un reporte nuevo.");
                }
                status = TicketStatus.EN_ATENCION;
                resolvedAt = null;
                resolutionSummary = null;
            }
            case ESPERANDO_USUARIO -> status = TicketStatus.EN_ATENCION;
            default -> {
                // ABIERTO y EN_ATENCION siguen igual: soporte aun no responde o ya esta en ello.
            }
        }
        lastUserMessageAt = now;
        updatedAt = now;
    }

    /** Soporte responde: queda esperando al usuario. No se responde un ticket resuelto o cerrado. */
    public void onSupportMessage(String agent, OffsetDateTime now) {
        if (!status.isActive()) {
            throw new TicketConflictException("No se puede responder un reporte " + status);
        }
        if (assignedTo == null) {
            assignedTo = agent;
        }
        status = TicketStatus.ESPERANDO_USUARIO;
        lastSupportMessageAt = now;
        updatedAt = now;
    }

    // ------------------------------------------------------------------ portal

    /**
     * Cambios que hace el portal: estado, prioridad y agente. {@code expectedVersion} es la version que el agente
     * vio; si otro la cambio entre medio, 409.
     */
    public void applySupportChange(long expectedVersion, TicketStatus newStatus, TicketPriority newPriority,
                                   String newAssignee, String newResolutionSummary, OffsetDateTime now) {
        if (expectedVersion != version) {
            throw new TicketConflictException("Otro agente modifico este reporte. Vuelve a cargarlo.");
        }
        if (status == TicketStatus.CERRADO) {
            throw new TicketConflictException("El reporte esta cerrado");
        }
        if (newPriority != null) {
            priority = newPriority;
        }
        if (newAssignee != null) {
            assignedTo = newAssignee.isBlank() ? null : newAssignee.strip();
        }
        if (newStatus != null && newStatus != status) {
            transitionTo(newStatus, newResolutionSummary, now);
        }
        updatedAt = now;
    }

    private void transitionTo(TicketStatus target, String summary, OffsetDateTime now) {
        switch (target) {
            case EN_ATENCION -> {
                // Tomar un ticket nuevo, retomarlo mientras se espera al usuario, o reabrir uno resuelto.
                if (status == TicketStatus.RESUELTO) {
                    resolvedAt = null;
                    resolutionSummary = null;
                }
                status = TicketStatus.EN_ATENCION;
            }
            case ESPERANDO_USUARIO -> {
                if (status != TicketStatus.EN_ATENCION) {
                    throw invalid(target);
                }
                status = TicketStatus.ESPERANDO_USUARIO;
            }
            case RESUELTO -> {
                if (!status.isActive()) {
                    throw invalid(target);
                }
                resolutionSummary = SupportText.require(summary, "El resumen de la resolucion",
                        SupportText.DESCRIPTION_MIN, SupportText.MAX);
                resolvedAt = now;
                status = TicketStatus.RESUELTO;
            }
            case CERRADO -> {
                if (status != TicketStatus.RESUELTO) {
                    throw invalid(target);
                }
                close(now);
            }
            case ABIERTO -> throw invalid(target);
        }
    }

    /** Cierre definitivo de un ticket resuelto (portal o job tras la ventana de reapertura). */
    public void close(OffsetDateTime now) {
        if (status != TicketStatus.RESUELTO) {
            throw invalid(TicketStatus.CERRADO);
        }
        status = TicketStatus.CERRADO;
        closedAt = now;
        updatedAt = now;
    }

    private TicketConflictException invalid(TicketStatus target) {
        return new TicketConflictException("Transicion de estado no permitida: " + status + " → " + target);
    }
}
