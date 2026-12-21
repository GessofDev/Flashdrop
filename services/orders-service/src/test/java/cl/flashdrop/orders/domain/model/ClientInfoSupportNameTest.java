package cl.flashdrop.orders.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** El portal de soporte ve solo el nombre y la inicial del apellido (Ley 21.719). */
class ClientInfoSupportNameTest {

    private static ClientInfo client(String first, String last) {
        return ClientInfo.builder().fullName(first + " " + last).firstName(first).lastName(last)
                .email("ana@example.com").phone("+56911111111").build();
    }

    @Test
    void nombreEInicialDelApellido() {
        assertEquals("Ana P.", client("Ana", "Pérez Soto").supportName());
    }

    @Test
    void conservaUnNombreCompuestoYPasaLaInicialAMayuscula() {
        assertEquals("Ana María P.", client(" Ana María ", " pérez").supportName());
    }

    @Test
    void sinApellidoSoloElNombre() {
        assertEquals("Ana", client("Ana", null).supportName());
        assertEquals("Ana", client("Ana", "  ").supportName());
    }

    @Test
    void sinNombreSoloLaInicial() {
        assertEquals("P.", client(null, "Pérez").supportName());
    }

    @Test
    void sinNingunoDeLosDosNoInventaUnNombre() {
        assertNull(ClientInfo.builder().fullName("Cliente").build().supportName());
    }

    @Test
    void elNombreCompletoSigueSiendoElDeSiempre() {
        ClientInfo info = ClientInfo.builder().fullName("Ana Pérez Soto").firstName("Ana").lastName("Pérez Soto").build();
        assertEquals("Ana Pérez Soto", info.fullName());
    }

    @Test
    void sinNombreElNombreDeLaAppSigueSiendoCliente() {
        assertEquals("Cliente", ClientInfo.builder().build().fullName());
    }
}
