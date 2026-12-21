package cl.flashdrop.orders.config;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @AfterEach
    void cleanMdc() {
        MDC.clear();
    }

    /** Ejecuta el filtro y devuelve el código que vio la cadena (lo que quedaría en cada línea de log). */
    private String idSeenByChain(String header) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (header != null) {
            request.addHeader(RequestIdFilter.HEADER, header);
        }
        List<String> seen = new ArrayList<>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.add(MDC.get(RequestIdFilter.MDC_KEY)));
        assertEquals(1, seen.size(), "la solicitud debe llegar a la cadena");
        return seen.get(0);
    }

    @Test
    void codigoValido_seConserva() throws Exception {
        assertEquals("req-1A2b-3c", idSeenByChain("req-1A2b-3c"));
    }

    @Test
    void uuid_seConserva() throws Exception {
        String uuid = UUID.randomUUID().toString();
        assertEquals(uuid, idSeenByChain(uuid));
    }

    @Test
    void justoEnElLimite_de64_seConserva() throws Exception {
        String limit = "a".repeat(64);
        assertEquals(limit, idSeenByChain(limit));
    }

    @Test
    void ausente_generaUnoNuevo() throws Exception {
        String id = idSeenByChain(null);
        assertNotNull(id);
        UUID.fromString(id);
    }

    @Test
    void demasiadoLargo_generaUnoNuevo() throws Exception {
        String tooLong = "a".repeat(65);
        String id = idSeenByChain(tooLong);
        assertNotEquals(tooLong, id);
        UUID.fromString(id);
    }

    @Test
    void invalido_generaUnoNuevo() throws Exception {
        // vacío, espacios, símbolos, salto de línea (falsificaría una línea de log) y letras fuera de ASCII
        for (String bad : List.of("", " ", "a b", "a;b", "a/b", "abc\n", "abc\r\nERROR falso", "añb", "a_b", "<x>")) {
            String id = idSeenByChain(bad);
            assertNotEquals(bad, id, "no debe aceptar: [" + bad.replace("\n", "\\n").replace("\r", "\\r") + "]");
            UUID.fromString(id);
        }
    }

    @Test
    void cadaSolicitudSinCodigo_recibeUnoDistinto() throws Exception {
        assertNotEquals(idSeenByChain(null), idSeenByChain(null));
    }

    @Test
    void alTerminar_borraElCodigo() throws Exception {
        idSeenByChain("req-1");
        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }

    @Test
    void siLaCadenaFalla_igualBorraElCodigo() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestIdFilter.HEADER, "req-falla");

        assertThrows(ServletException.class, () -> filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> {
                    assertEquals("req-falla", MDC.get(RequestIdFilter.MDC_KEY));
                    throw new ServletException("falla");
                }));

        assertNull(MDC.get(RequestIdFilter.MDC_KEY));
    }

    @Test
    void elPatronDeLogMuestraElCodigo() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            assertNotNull(in);
            properties.load(in);
        }
        String pattern = properties.getProperty("logging.pattern.level");
        assertNotNull(pattern, "sin logging.pattern.level el código no sale en ninguna línea");
        assertTrue(pattern.contains("%X{" + RequestIdFilter.MDC_KEY), pattern);
    }
}
