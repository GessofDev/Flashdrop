package cl.flashdrop.orders.domain.model.support;

import cl.flashdrop.orders.domain.exception.TicketValidationException;

/**
 * Validacion del texto libre de los tickets: se recorta, se exige un largo y se rechaza HTML y caracteres de
 * control. El texto puede traer datos personales: nunca se escribe en los logs.
 */
public final class SupportText {

    public static final int DESCRIPTION_MIN = 10;
    public static final int MESSAGE_MIN = 2;
    public static final int MAX = 1000;
    public static final String ANONYMIZED = "[eliminado por solicitud del titular]";

    private SupportText() {
    }

    public static String require(String raw, String field, int min, int max) {
        String text = raw == null ? "" : raw.strip();
        if (text.length() < min || text.length() > max) {
            throw new TicketValidationException(field + " debe tener entre " + min + " y " + max + " caracteres");
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '<' || c == '>') {
                throw new TicketValidationException(field + " no puede contener los caracteres < ni >");
            }
            if (Character.isISOControl(c) && c != '\n' && c != '\t') {
                throw new TicketValidationException(field + " contiene caracteres no permitidos");
            }
        }
        return text;
    }
}
