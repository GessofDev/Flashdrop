package cl.flashdrop.orders.domain.model.support;

import cl.flashdrop.orders.domain.model.Role;

import java.util.EnumSet;
import java.util.Set;

/**
 * Motivos que se pueden reportar desde la app, con quien puede usarlos, si exigen un pedido y la prioridad con
 * que llegan al portal.
 */
public enum TicketCategory {
    DEMORA(EnumSet.of(Role.CLIENTE, Role.RESTAURANTE), true, TicketPriority.MEDIA, false),
    PEDIDO_NO_LLEGA(EnumSet.of(Role.CLIENTE), true, TicketPriority.ALTA, false),
    PEDIDO_INCORRECTO(EnumSet.of(Role.CLIENTE), true, TicketPriority.MEDIA, false),
    COBRO(EnumSet.of(Role.CLIENTE), true, TicketPriority.MEDIA, false),
    PIN_NO_FUNCIONA(EnumSet.of(Role.REPARTIDOR), true, TicketPriority.ALTA, false),
    CLIENTE_AUSENTE(EnumSet.of(Role.REPARTIDOR), true, TicketPriority.ALTA, false),
    LOCAL_NO_ENTREGA(EnumSet.of(Role.REPARTIDOR), true, TicketPriority.ALTA, false),
    SIN_REPARTIDOR(EnumSet.of(Role.RESTAURANTE), true, TicketPriority.ALTA, false),
    ACCESO_CUENTA(EnumSet.of(Role.CLIENTE, Role.REPARTIDOR, Role.RESTAURANTE), false, TicketPriority.MEDIA, false),
    SEGURIDAD(EnumSet.of(Role.CLIENTE, Role.REPARTIDOR, Role.RESTAURANTE), false, TicketPriority.ALTA, true),
    OTRO(EnumSet.of(Role.CLIENTE, Role.REPARTIDOR, Role.RESTAURANTE), false, TicketPriority.BAJA, false);

    private final Set<Role> allowedRoles;
    private final boolean requiresOrder;
    private final TicketPriority defaultPriority;
    private final boolean immediateRisk;

    TicketCategory(Set<Role> allowedRoles, boolean requiresOrder, TicketPriority defaultPriority, boolean immediateRisk) {
        this.allowedRoles = EnumSet.copyOf(allowedRoles);
        this.requiresOrder = requiresOrder;
        this.defaultPriority = defaultPriority;
        this.immediateRisk = immediateRisk;
    }

    /** Roles que reportan desde la app. Soporte atiende, no reporta. */
    public static boolean isReporter(Role role) {
        return role == Role.CLIENTE || role == Role.REPARTIDOR || role == Role.RESTAURANTE;
    }

    public boolean allows(Role role) {
        return allowedRoles.contains(role);
    }

    public boolean requiresOrder() {
        return requiresOrder;
    }

    public TicketPriority defaultPriority() {
        return defaultPriority;
    }

    public boolean immediateRisk() {
        return immediateRisk;
    }
}
