package cl.flashdrop.orders.application.usecase.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Limites y plazos de soporte, configurables sin desplegar codigo. */
@Component
public class SupportSettings {

    private final int maxTicketsPerHour;
    private final int maxMessagesPerHour;
    private final Duration reopenWindow;
    private final int retentionMonths;

    public SupportSettings(@Value("${flashdrop.support.max-tickets-per-hour:5}") int maxTicketsPerHour,
                           @Value("${flashdrop.support.max-messages-per-hour:20}") int maxMessagesPerHour,
                           @Value("${flashdrop.support.reopen-days:7}") int reopenDays,
                           @Value("${flashdrop.support.retention-months:24}") int retentionMonths) {
        this.maxTicketsPerHour = maxTicketsPerHour;
        this.maxMessagesPerHour = maxMessagesPerHour;
        this.reopenWindow = Duration.ofDays(reopenDays);
        this.retentionMonths = retentionMonths;
    }

    public int maxTicketsPerHour() {
        return maxTicketsPerHour;
    }

    public int maxMessagesPerHour() {
        return maxMessagesPerHour;
    }

    public Duration reopenWindow() {
        return reopenWindow;
    }

    public int retentionMonths() {
        return retentionMonths;
    }
}
