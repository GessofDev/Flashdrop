package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.GetSupportRestaurantMetricsUseCase;
import cl.flashdrop.orders.application.usecase.support.SearchSupportOrdersUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
import cl.flashdrop.orders.infrastructure.api.dto.response.SupportOrderSearchResponse;
import cl.flashdrop.orders.application.usecase.support.SupportReleaseOrderUseCase;
import cl.flashdrop.orders.infrastructure.adapter.outbound.IdConverter;
import cl.flashdrop.orders.infrastructure.api.dto.request.SupportReleaseRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.SupportReleaseResponse;
import cl.flashdrop.orders.domain.exception.TicketValidationException;
import cl.flashdrop.orders.domain.model.support.TicketPriority;
import cl.flashdrop.orders.domain.model.support.TicketStatus;
import cl.flashdrop.orders.infrastructure.api.dto.request.SupportMessageRequest;
import cl.flashdrop.orders.infrastructure.api.dto.request.UpdateSupportTicketRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.InternalSupportTicketResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.SupportOrderDetailResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/**
 * API interna del portal de soporte. La protege el {@code InternalApiKeyFilter} (prefijo {@code /api/internal/}).
 * Toda escritura exige {@code X-Support-Actor} con el correo del agente.
 */
@RestController
@RequestMapping("/api/internal/support")
@RequiredArgsConstructor
public class InternalSupportController {

    static final String ACTOR_HEADER = "X-Support-Actor";

    private final InternalSupportTicketsUseCase tickets;
    private final SupportOrderDetailUseCase orderDetail;
    private final SupportReleaseOrderUseCase releaseOrder;
    private final SearchSupportOrdersUseCase searchOrders;
    private final GetSupportRestaurantMetricsUseCase restaurantMetrics;

    @GetMapping("/tickets")
    public InternalSupportTicketResponse.SyncPage sync(
            @RequestParam(value = "since", required = false) String since,
            @RequestParam(value = "afterId", required = false) Long afterId,
            @RequestParam(value = "limit", defaultValue = "100") int limit) {
        InternalSupportTicketsUseCase.SyncPage page = tickets.sync(parseInstant(since), afterId, limit);
        return new InternalSupportTicketResponse.SyncPage(
                page.tickets().stream().map(InternalSupportTicketResponse::from).toList(),
                page.nextSince(), page.nextAfterId());
    }

    @GetMapping("/tickets/{id}")
    public InternalSupportTicketResponse get(@PathVariable("id") Long id) {
        return InternalSupportTicketResponse.from(tickets.get(id));
    }

    @PostMapping("/tickets/{id}/messages")
    public ResponseEntity<InternalSupportTicketResponse> reply(
            @PathVariable("id") Long id,
            @RequestHeader(value = ACTOR_HEADER, required = false) String actor,
            @Valid @RequestBody SupportMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(InternalSupportTicketResponse.from(tickets.reply(id, actor, request.body())));
    }

    @PatchMapping("/tickets/{id}")
    public InternalSupportTicketResponse update(
            @PathVariable("id") Long id,
            @RequestHeader(value = ACTOR_HEADER, required = false) String actor,
            @Valid @RequestBody UpdateSupportTicketRequest request) {
        return InternalSupportTicketResponse.from(tickets.update(id, actor, new InternalSupportTicketsUseCase.Change(
                request.version(),
                SupportEnums.parse(TicketStatus.class, request.status(), "status"),
                SupportEnums.parse(TicketPriority.class, request.priority(), "priority"),
                request.assignedTo(),
                request.resolutionSummary())));
    }

    /** Buscador. {@code from} se incluye y {@code to} se excluye, ambos ISO-8601 con zona. */
    @GetMapping("/orders")
    public SupportOrderSearchResponse searchOrders(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "restaurantId", required = false) Long restaurantId,
            @RequestParam(value = "courierId", required = false) Long courierId,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        return SupportOrderSearchResponse.from(searchOrders.execute(new SearchSupportOrdersUseCase.Criteria(q, status,
                parseZoned(from, "from"), parseZoned(to, "to"), restaurantId, courierId, page, size)));
    }

    /**
     * Metricas de un comercio. Sin fechas, los ultimos 30 dias. Un comercio sin pedidos devuelve ceros: orders no
     * sabe que comercios existen, asi que no responde 404.
     */
    @GetMapping("/restaurants/{restaurantId}/metrics")
    public GetSupportRestaurantMetricsUseCase.Metrics restaurantMetrics(
            @PathVariable("restaurantId") Long restaurantId,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to) {
        return restaurantMetrics.execute(restaurantId, parseZoned(from, "from"), parseZoned(to, "to"));
    }

    @GetMapping("/orders/{orderId}")
    public SupportOrderDetailResponse order(@PathVariable("orderId") String orderId) {
        return SupportOrderDetailResponse.from(orderDetail.execute(OrderIdResolver.resolve(orderId)));
    }

    /**
     * Delivery lo llama al bloquear con {@code force=true}, con el repartidor ya bloqueado. Es reintentable: ver
     * {@link SupportReleaseOrderUseCase}.
     */
    @PostMapping("/orders/{orderId}/release")
    public SupportReleaseResponse release(
            @PathVariable("orderId") String orderId,
            @RequestHeader(value = ACTOR_HEADER, required = false) String actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SupportReleaseRequest request) {
        var result = releaseOrder.execute(OrderIdResolver.resolve(orderId), IdConverter.toUuid(request.courierId()),
                actor, idempotencyKey, request.reason());
        return new SupportReleaseResponse(IdConverter.toLong(result.order().getId()), request.courierId(),
                result.order().getStatus().getValue(), result.alreadyReleased());
    }

    private static OffsetDateTime parseZoned(String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return OffsetDateTime.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new TicketValidationException(field + " debe ser una fecha ISO-8601 con zona, por ejemplo 2026-12-10T12:00:00Z");
        }
    }

    private static OffsetDateTime parseInstant(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return OffsetDateTime.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new TicketValidationException("since debe ser una fecha ISO-8601 con zona, por ejemplo 2026-12-10T12:00:00Z");
        }
    }
}
