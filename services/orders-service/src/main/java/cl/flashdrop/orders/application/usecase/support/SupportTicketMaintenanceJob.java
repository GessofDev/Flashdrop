package cl.flashdrop.orders.application.usecase.support;

import cl.flashdrop.orders.domain.model.support.SupportTicket;
import cl.flashdrop.orders.domain.port.SupportTicketRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Mantenimiento de tickets: cierra los resueltos que pasaron la ventana de reapertura y borra el texto de los
 * cerrados que superan el plazo de retencion (Ley 21.719).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SupportTicketMaintenanceJob {

    static final int BATCH_SIZE = 200;

    private final SupportTicketRepositoryPort tickets;
    private final SupportSettings settings;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${flashdrop.support.maintenance-delay-ms:3600000}")
    public void run() {
        try {
            closeExpiredResolved();
            anonymizeExpiredClosed();
        } catch (RuntimeException e) {
            log.warn("Mantenimiento de tickets de soporte fallo; se reintenta en el proximo ciclo: {}", e.getMessage());
        }
    }

    @Transactional
    public int closeExpiredResolved() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int closed = 0;
        for (SupportTicket ticket : tickets.findResolvedBefore(now.minus(settings.reopenWindow()), BATCH_SIZE)) {
            ticket.close(now);
            tickets.save(ticket);
            closed++;
        }
        if (closed > 0) log.info("Tickets de soporte cerrados por vencer la ventana de reapertura: {}", closed);
        return closed;
    }

    @Transactional
    public int anonymizeExpiredClosed() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        int count = tickets.anonymizeClosedBefore(now.minusMonths(settings.retentionMonths()), now);
        if (count > 0) log.info("Tickets de soporte anonimizados por retencion: {}", count);
        return count;
    }
}
