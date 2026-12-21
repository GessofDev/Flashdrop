package cl.flashdrop.orders.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;

import java.util.UUID;

/**
 * Representa un cliente de Orders (propietario del negocio).
 *
 * <p>Combina la fila de la tabla {@code client} (Orders) con los datos de usuario
 * provistos por Auth (C-4) mediante {@code UserPort}, evitando el acceso directo
 * a la tabla {@code users}.</p>
 */
@Value
@AllArgsConstructor
@Builder
public class ClientInfo {

    UUID clientId;
    String fullName;
    String firstName;
    String lastName;
    String email;
    String phone;

    /**
     * Nombre minimo para soporte (Ley 21.719): el nombre y la inicial del apellido, como "Ana P.". {@code null} si
     * Auth no entrego ni nombre ni apellido (no se inventa uno).
     */
    public String supportName() {
        boolean hasFirst = firstName != null && !firstName.isBlank();
        boolean hasLast = lastName != null && !lastName.isBlank();
        if (hasFirst && hasLast) {
            return firstName.trim() + " " + Character.toUpperCase(lastName.trim().charAt(0)) + ".";
        }
        if (hasFirst) {
            return firstName.trim();
        }
        if (hasLast) {
            return Character.toUpperCase(lastName.trim().charAt(0)) + ".";
        }
        return null;
    }

    /** Nombre descriptivo usado en las respuestas de la API. */
    public String fullName() {
        return fullName != null ? fullName : "Cliente";
    }
}
