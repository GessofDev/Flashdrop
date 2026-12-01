package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.application.service.OrderPolicyResolver;
import cl.flashdrop.orders.domain.model.OrderPolicy;
import cl.flashdrop.orders.domain.port.OrderPolicyRepositoryPort;
import cl.flashdrop.orders.infrastructure.api.dto.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Plazos globales de los pedidos (F7 y F8). Solo el administrador (ver {@code AdminAccess}).
 *
 * <ul>
 *   <li>{@code courierWaitMinutes}: cuanto se espera un repartidor desde que el pedido queda listo para retiro.
 *       Pasado el plazo sin repartidor, el pedido se cancela. Es el mismo para todos los locales.</li>
 *   <li>{@code paymentExpirationMinutes} y {@code customerCancelWindowMinutes}: los demas plazos globales.</li>
 * </ul>
 *
 * <p>La aceptacion de la tienda es manual, sin vencimiento automatico: la columna
 * {@code store_response_minutes} sigue en la base pero no se usa ni se expone aqui.</p>
 */
@RestController
@RequestMapping("/api/admin/order-policy")
@RequiredArgsConstructor
public class AdminOrderPolicyController {

    public record PolicyBody(
            @NotNull @Min(OrderPolicy.MIN_MINUTES) @Max(OrderPolicy.MAX_MINUTES) Integer paymentExpirationMinutes,
            @NotNull @Min(0) @Max(OrderPolicy.MAX_MINUTES) Integer customerCancelWindowMinutes,
            @NotNull @Min(OrderPolicy.MIN_MINUTES) @Max(OrderPolicy.MAX_MINUTES) Integer courierWaitMinutes,
            // Opcional para no romper a quien ya usa la API: sin valor se conserva el actual.
            @Min(OrderPolicy.MIN_MINUTES) @Max(OrderPolicy.MAX_MINUTES) Integer storeResponseMinutes) {
    }

    private final OrderPolicyRepositoryPort policies;
    private final OrderPolicyResolver policyResolver;
    private final CurrentUserResolver currentUserResolver;

    @GetMapping
    public ApiResponse<PolicyBody> get() {
        currentUserResolver.requireAdminUserId();
        return ApiResponse.success(toBody(policyResolver.effectiveFor(null)));
    }

    @PutMapping
    public ApiResponse<PolicyBody> replace(@Valid @RequestBody PolicyBody body) {
        UUID adminId = currentUserResolver.requireAdminUserId();
        policies.save(OrderPolicy.builder()
                .paymentExpirationMinutes(body.paymentExpirationMinutes())
                .storeResponseMinutes(body.storeResponseMinutes() != null
                        ? body.storeResponseMinutes()
                        : policyResolver.effectiveFor(null).storeResponseMinutes())
                .customerCancelWindowMinutes(body.customerCancelWindowMinutes())
                .courierWaitMinutes(body.courierWaitMinutes())
                .build(), adminId);
        return ApiResponse.success("Plazos actualizados", toBody(policyResolver.effectiveFor(null)));
    }

    private static PolicyBody toBody(OrderPolicy.Effective e) {
        return new PolicyBody(e.paymentExpirationMinutes(), e.customerCancelWindowMinutes(), e.courierWaitMinutes(),
                e.storeResponseMinutes());
    }
}
