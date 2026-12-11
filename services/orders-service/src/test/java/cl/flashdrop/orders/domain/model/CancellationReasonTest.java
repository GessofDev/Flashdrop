package cl.flashdrop.orders.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CancellationReasonTest {

    @Test
    void isStoreReason_motivosDeLaTienda_esVerdadero() {
        assertTrue(CancellationReason.SIN_STOCK.isStoreReason());
        assertTrue(CancellationReason.OTRO.isStoreReason());
    }

    @Test
    void isStoreReason_motivosDelSistemaYDelRepartidor_esFalso() {
        assertFalse(CancellationReason.NO_COURIER.isStoreReason());
        assertFalse(CancellationReason.NO_STORE_RESPONSE.isStoreReason());
        assertFalse(CancellationReason.ANULADO_TRAS_RETIRO.isStoreReason());
        assertFalse(CancellationReason.CODIGO_AGOTADO.isStoreReason());
        assertFalse(CancellationReason.PAGO_VENCIDO.isStoreReason());
    }

    @Test
    void fromCode_codigoNuevo_devuelveElMotivo() {
        assertEquals(CancellationReason.CODIGO_AGOTADO, CancellationReason.fromCode("CODIGO_AGOTADO"));
    }
}
