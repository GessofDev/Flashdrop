package cl.flashdrop.orders.infrastructure.api;

import cl.flashdrop.orders.domain.exception.TicketValidationException;

import java.util.Arrays;
import java.util.Locale;

/** Convierte texto de la API a un enum con un 400 claro en vez de un 500. */
final class SupportEnums {

    private SupportEnums() {
    }

    static <E extends Enum<E>> E parse(Class<E> type, String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Enum.valueOf(type, raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new TicketValidationException(field + " invalido. Valores: " + Arrays.toString(type.getEnumConstants()));
        }
    }
}
