package com.flashdrop.auth.infrastructure.adapter.inbound.rest;

import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.inbound.AccountSuspensionUseCase;
import com.flashdrop.auth.infrastructure.adapter.inbound.rest.dto.SuspensionRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Suspensión de cuentas para el portal de soporte (lo llama delivery-service al bloquear a un
 * repartidor, o el portal directamente). Protegido por X-Internal-Api-Key como todo /api/internal.
 *
 * <p>X-Support-Actor lleva el correo del ejecutivo que hace la acción; queda en la bitácora.
 */
@RestController
@RequestMapping("/api/internal/support/users")
public class InternalSupportUserController {

    static final String ACTOR_HEADER = "X-Support-Actor";

    private final AccountSuspensionUseCase suspensions;

    public InternalSupportUserController(AccountSuspensionUseCase suspensions) {
        this.suspensions = suspensions;
    }

    @PostMapping("/{userId}/suspend")
    public SuspensionStatus suspend(@PathVariable Long userId,
                                    @RequestBody SuspensionRequest request,
                                    @RequestHeader(name = ACTOR_HEADER, required = false) String actor,
                                    HttpServletRequest http) {
        return suspensions.suspend(userId, request.reason(), actor, ClientIpResolver.resolve(http));
    }

    @PostMapping("/{userId}/reactivate")
    public SuspensionStatus reactivate(@PathVariable Long userId,
                                       @RequestBody SuspensionRequest request,
                                       @RequestHeader(name = ACTOR_HEADER, required = false) String actor,
                                       HttpServletRequest http) {
        return suspensions.reactivate(userId, request.reason(), actor, ClientIpResolver.resolve(http));
    }

    @GetMapping("/{userId}/suspension")
    public SuspensionStatus status(@PathVariable Long userId) {
        return suspensions.status(userId);
    }
}
