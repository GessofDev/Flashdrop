package cl.flashdrop.orders.infrastructure.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO para actualizar el estado de un pedido.
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateOrderStatusRequest {

    @NotBlank(message = "El estado es obligatorio")
    private String status;

    /**
     * Motivo al rechazar. Opcional mientras haya APK instaladas que no lo envian.
     * SIN_STOCK, LOCAL_CERRADO, ALTA_DEMANDA, FUERA_COBERTURA u OTRO.
     */
    @Size(max = 40, message = "El motivo no es valido")
    private String reasonCode;

    /** Detalle del motivo; obligatorio cuando es OTRO. */
    @Size(max = 200, message = "El detalle del motivo no puede superar los 200 caracteres")
    private String reasonText;
}
