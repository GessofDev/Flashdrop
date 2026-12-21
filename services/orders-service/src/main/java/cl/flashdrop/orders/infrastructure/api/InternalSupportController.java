package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.InternalSupportTicketsUseCase;
import cl.flashdrop.orders.application.usecase.support.SupportOrderDetailUseCase;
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

    private static OffsetDateTime parseInstant(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return OffsetDateTime.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw new TicketValidationException("since debe ser una fecha ISO-8601 con zona, por ejemplo 2026-12-10T12:00:00Z");
        }
    }
}
