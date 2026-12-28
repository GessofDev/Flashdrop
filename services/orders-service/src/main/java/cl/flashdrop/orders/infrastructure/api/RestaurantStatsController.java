package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.dto.OperationsStats;
import cl.flashdrop.orders.application.dto.PeakHoursStats;
import cl.flashdrop.orders.application.dto.StatsExportResult;
import cl.flashdrop.orders.application.dto.StatsOverview;
import cl.flashdrop.orders.application.dto.SupportTicketsStats;
import cl.flashdrop.orders.application.dto.ZonesAndCustomersStats;
import cl.flashdrop.orders.application.usecase.GetRestaurantStatsUseCase;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Restaurant analytics endpoints backed by existing orders-service tables.
 * Restricted to the RESTAURANTE role; ownership is verified in {@link GetRestaurantStatsUseCase}.
 */
@RestController
@RequestMapping("/api/orders/restaurants/{id}/stats")
@RequiredArgsConstructor
public class RestaurantStatsController {

    private static final String UTF8_BOM = "\uFEFF";
    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final GetRestaurantStatsUseCase statsUseCase;
    private final CurrentUserResolver currentUserResolver;

    @GetMapping("/overview")
    public ApiResponse<StatsOverview> getOverview(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(value = "groupBy", defaultValue = "day") String groupBy,
            @RequestParam(value = "tz", defaultValue = GetRestaurantStatsUseCase.DEFAULT_TIMEZONE) String tz) {
        UUID currentUserId = requireRestaurantUser();
        StatsOverview overview = statsUseCase.executeOverview(
                currentUserId, IdConverter.toUuid(restaurantIdLong), from, to, groupBy, tz);
        return ApiResponse.success(overview);
    }

    @GetMapping("/peak-hours")
    public ApiResponse<PeakHoursStats> getPeakHours(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(value = "tz", defaultValue = GetRestaurantStatsUseCase.DEFAULT_TIMEZONE) String tz) {
        UUID currentUserId = requireRestaurantUser();
        PeakHoursStats peakHours = statsUseCase.executePeakHours(
                currentUserId, IdConverter.toUuid(restaurantIdLong), from, to, tz);
        return ApiResponse.success(peakHours);
    }

    @GetMapping("/operations")
    public ApiResponse<OperationsStats> getOperations(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        UUID currentUserId = requireRestaurantUser();
        OperationsStats operations = statsUseCase.executeOperations(
                currentUserId, IdConverter.toUuid(restaurantIdLong), from, to);
        return ApiResponse.success(operations);
    }

    @GetMapping("/zones-and-customers")
    public ApiResponse<ZonesAndCustomersStats> getZonesAndCustomers(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        UUID currentUserId = requireRestaurantUser();
        ZonesAndCustomersStats stats = statsUseCase.executeZonesAndCustomers(
                currentUserId, IdConverter.toUuid(restaurantIdLong), from, to);
        return ApiResponse.success(stats);
    }

    @GetMapping("/support-tickets")
    public ApiResponse<SupportTicketsStats> getSupportTickets(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {
        UUID currentUserId = requireRestaurantUser();
        SupportTicketsStats stats = statsUseCase.executeSupportTickets(
                currentUserId, IdConverter.toUuid(restaurantIdLong), from, to);
        return ApiResponse.success(stats);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @PathVariable("id") Long restaurantIdLong,
            @RequestParam("dataset") String dataset,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(value = "tz", defaultValue = GetRestaurantStatsUseCase.DEFAULT_TIMEZONE) String tz) {
        UUID currentUserId = requireRestaurantUser();
        StatsExportResult export = statsUseCase.executeExportCsv(
                currentUserId, IdConverter.toUuid(restaurantIdLong), dataset, from, to, tz);
        byte[] payload = (UTF8_BOM + export.csvContent()).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(TEXT_CSV_UTF8)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + export.filename() + "\"")
                .body(payload);
    }

    private UUID requireRestaurantUser() {
        if (!currentUserResolver.hasRole(Role.RESTAURANTE)) {
            throw new AccessDeniedException("Solo los restaurantes pueden consultar sus ventas");
        }
        return currentUserResolver.requireCurrentUserId();
    }
}
