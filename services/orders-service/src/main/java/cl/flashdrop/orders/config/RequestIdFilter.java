package cl.flashdrop.orders.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Deja el código de la solicitud ({@code X-Request-Id}) en cada línea de log de esa solicitud.
 *
 * <p>El portal de soporte genera ese código, lo muestra cuando un servicio falla y lo envía en este header: con él,
 * desarrollo encuentra aquí el log exacto. Corre antes que la cadena de seguridad, para que también lleven el código
 * los rechazos que dan {@link InternalApiKeyFilter} y {@link JwtValidationFilter} (401 y 403).</p>
 *
 * <p>Solo se acepta un código de letras, números y guiones, de hasta {@value #MAX_LENGTH} caracteres: lo demás
 * (espacios, saltos de línea, símbolos) permitiría falsificar líneas de log. Si falta o no cumple, se genera uno.
 * El código se borra al terminar la solicitud, aunque falle, para que un hilo reutilizado no arrastre el anterior.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Request-Id";
    /** Nombre de la clave en el MDC; es el que usa {@code logging.pattern.level}. */
    static final String MDC_KEY = "requestId";
    static final int MAX_LENGTH = 64;

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{1," + MAX_LENGTH + "}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        MDC.put(MDC_KEY, resolve(request.getHeader(HEADER)));
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** El código recibido si es válido; si no, uno nuevo. */
    static String resolve(String received) {
        if (received != null && VALID.matcher(received).matches()) {
            return received;
        }
        return UUID.randomUUID().toString();
    }
}
