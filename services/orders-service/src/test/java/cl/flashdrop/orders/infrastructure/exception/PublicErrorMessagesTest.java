package cl.flashdrop.orders.infrastructure.exception;

import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.infrastructure.api.dto.response.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Lo que ve quien usa la app ante un error: sin textos internos y con el mismo codigo HTTP de antes.
 * QA del comercio, D-14, D-29 y la parte de D-04 que exponia errores de otro servicio.
 */
class PublicErrorMessagesTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Transicion de estado no permitida: Preparando -> Preparando | Este pedido ya fue actualizado. Revisa su estado.",
            "Transicion de estado no permitida: el pedido cambio de estado. Actualiza e intenta nuevamente | Este pedido ya fue actualizado. Revisa su estado.",
            "Transicion de estado no permitida: Preparando -> Cancelado | Tu pedido ya está en preparación, contacta a la tienda.",
            "Transicion de estado no permitida: Listo para retiro -> Cancelado | Tu pedido ya está en preparación, contacta a la tienda.",
            "Transicion de estado no permitida: pedido asignado a un repartidor; contacta a soporte | Este pedido ya tiene un repartidor asignado. Contacta a soporte.",
            "Transicion de estado no permitida: la entrega se confirma con el codigo de verificacion (POST /api/orders/{id}/deliver) | La entrega se confirma con el código de verificación del cliente."
    })
    void conflictoDeEstado_sigueEn409_conUnMensajeParaPersonas(String interno, String publico) {
        ResponseEntity<ErrorResponse> response = handler.handleDomainException(new OrderDomainException(interno));

        assertEquals(409, response.getBody().status());
        assertEquals(publico, response.getBody().message());
    }

    @Test
    void losDemasMensajesDeDominioNoCambian() {
        ResponseEntity<ErrorResponse> response =
                handler.handleDomainException(new OrderDomainException("Pedido no encontrado"));

        assertEquals(404, response.getBody().status());
        assertEquals("Pedido no encontrado", response.getBody().message());
    }

    @Test
    void rutaInexistente_es404() {
        ResponseEntity<ErrorResponse> response = handler.handleNoResource(
                new NoResourceFoundException(HttpMethod.POST, "api/orders/1/reject"));

        assertEquals(404, response.getBody().status());
        assertEquals("NOT_FOUND", response.getBody().error());
        assertEquals("Recurso no encontrado", response.getBody().message());
    }

    @Test
    void errorInesperado_noExponeElTextoDeLaExcepcion() {
        ResponseEntity<ErrorResponse> response =
                handler.handleGenericException(new IllegalStateException("tabla secreta public.orders"));

        assertEquals(500, response.getBody().status());
        assertEquals("Error interno del servidor", response.getBody().message());
    }

    @Test
    void errorRespondidoPorOtroServicio_noExponeSuCuerpo() {
        HttpClientErrorException causa = HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null,
                "{\"message\":\"No route found for orderId=2\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);

        ResponseEntity<ErrorResponse> response = handler.handleExternalService(
                new ExternalServiceException(HttpStatus.BAD_REQUEST, "Delivery error: " + causa.getMessage(), causa));

        assertEquals(400, response.getBody().status());
        assertFalse(response.getBody().message().contains("No route found"));
        assertEquals("No se pudo completar la operación. Intenta nuevamente.", response.getBody().message());
    }

    @Test
    void servicioCaido_conservaSuMensaje() {
        ResponseEntity<ErrorResponse> response = handler.handleExternalService(new ExternalServiceException(
                HttpStatus.SERVICE_UNAVAILABLE, "Delivery no disponible", new ResourceAccessException("timeout")));

        assertEquals("Delivery no disponible", response.getBody().message());
    }
}
