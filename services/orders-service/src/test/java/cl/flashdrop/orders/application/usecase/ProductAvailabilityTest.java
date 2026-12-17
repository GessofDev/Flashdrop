package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.ProductInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductAvailabilityTest {

    private static ProductInfo product(String name, boolean available) {
        return ProductInfo.builder().id(UUID.randomUUID()).name(name).available(available).build();
    }

    private static String messageFor(ProductInfo... products) {
        return assertThrows(OrderDomainException.class,
                () -> ProductAvailability.requireAvailable(List.of(products))).getMessage();
    }

    @Test
    void everythingAvailable_passes() {
        assertDoesNotThrow(() -> ProductAvailability.requireAvailable(List.of(product("Pizza", true))));
    }

    @Test
    void severalSoldOut_areAllNamed_andTrimmed() {
        assertEquals("Ya no están disponibles: Pizza, Burger",
                messageFor(product(" Pizza ", false), product("Papas", true), product("Burger", false)));
    }

    @Test
    void withoutAName_saysWhichKindOfThingItIs() {
        assertEquals("Ya no está disponible: un producto del carrito", messageFor(product(null, false)));
        assertEquals("Ya no está disponible: un producto del carrito", messageFor(product("  ", false)));
    }
}
