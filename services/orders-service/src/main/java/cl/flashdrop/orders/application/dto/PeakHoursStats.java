package cl.flashdrop.orders.application.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Order volume and delivered revenue grouped by ISO weekday (1=Monday..7=Sunday) and hour (0..23).
 */
public record PeakHoursStats(
        UUID restaurantId,
        OffsetDateTime from,
        OffsetDateTime to,
        String timezone,
        List<PeakHourCell> cells
) {

    public record PeakHourCell(int weekday, int hour, long orderCount, BigDecimal revenue) {}
}
