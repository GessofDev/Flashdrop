package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.usecase.support.CreateSupportTicketUseCase;
import cl.flashdrop.orders.application.usecase.support.TicketView;
import cl.flashdrop.orders.application.usecase.support.UserSupportTicketsUseCase;
import cl.flashdrop.orders.domain.model.Role;
import cl.flashdrop.orders.domain.model.support.TicketCategory;
import cl.flashdrop.orders.infrastructure.api.dto.request.CreateSupportTicketRequest;
import cl.flashdrop.orders.infrastructure.api.dto.request.SupportMessageRequest;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import cl.flashdrop.orders.infrastructure.api.dto.response.SupportTicketResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Incidencias desde la app (cliente, repartidor y local). El usuario y sus roles salen del JWT. Un ticket ajeno
 * responde 404, igual que uno inexistente.
 */
@RestController
@RequestMapping("/api/support/tickets")
@RequiredArgsConstructor
public class SupportTicketController {

    private final CreateSupportTicketUseCase createUseCase;
    private final UserSupportTicketsUseCase userTickets;
    private final CurrentUserResolver currentUser;

    @PostMapping
    public ResponseEntity<ApiResponse<SupportTicketResponse>> create(
            @Valid @RequestBody CreateSupportTicketRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        UUID orderId = request.orderId() == null || request.orderId().isBlank()
                ? null : OrderIdResolver.resolve(request.orderId().strip());
        CreateSupportTicketUseCase.Result result = createUseCase.execute(new CreateSupportTicketUseCase.Command(
                currentUser.requireCurrentUserId(),
                currentUser.requireCurrentRoles(),
                SupportEnums.parse(Role.class, request.as(), "as"),
                orderId,
                SupportEnums.parse(TicketCategory.class, request.category(), "category"),
                request.description(),
                idempotencyKey));
        SupportTicketResponse body = SupportTicketResponse.from(
                userTickets.get(result.ticket().getReporterUserId(), result.ticket().getId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(
                result.replayed() ? "Reporte ya registrado" : "Reporte creado", body));
    }

    @GetMapping
    public ApiResponse<List<SupportTicketResponse>> mine(
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size) {
        List<TicketView> views = userTickets.list(currentUser.requireCurrentUserId(), page, size);
        return ApiResponse.success(views.stream().map(SupportTicketResponse::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<SupportTicketResponse> get(@PathVariable("id") Long id) {
        return ApiResponse.success(SupportTicketResponse.from(userTickets.get(currentUser.requireCurrentUserId(), id)));
    }

    @PostMapping("/{id}/messages")
    public ResponseEntity<ApiResponse<SupportTicketResponse>> reply(
            @PathVariable("id") Long id, @Valid @RequestBody SupportMessageRequest request) {
        TicketView view = userTickets.reply(currentUser.requireCurrentUserId(), id, request.body());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Mensaje enviado", SupportTicketResponse.from(view)));
    }
}
