package cl.flashdrop.orders.application.usecase;

import cl.flashdrop.orders.domain.exception.OrderDomainException;
import cl.flashdrop.orders.domain.model.ProductInfo;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Rechaza un pedido o una cotización con productos agotados, nombrándolos.
 *
 * <p>Quien compra necesita saber qué plato quitar del carrito: un mensaje genérico
 * ("uno o más productos") lo obliga a adivinar. La web busca estos nombres en el
 * mensaje para ofrecer quitarlos. El mensaje empieza con "Ya no está disponible" o
 * "Ya no están disponibles", y {@code GlobalExceptionHandler} lo responde con 404,
 * como antes.</p>
 */
final class ProductAvailability {

    private ProductAvailability() {
    }

    static void requireAvailable(List<ProductInfo> products) {
        List<String> unavailable = products.stream()
                .filter(product -> !product.isAvailable())
                .map(ProductAvailability::displayName)
                .collect(Collectors.toList());
        if (unavailable.isEmpty()) {
            return;
        }
        if (unavailable.size() == 1) {
            throw new OrderDomainException("Ya no está disponible: " + unavailable.get(0));
        }
        throw new OrderDomainException("Ya no están disponibles: " + String.join(", ", unavailable));
    }

    private static String displayName(ProductInfo product) {
        String name = product.getName();
        return name == null || name.isBlank() ? "un producto del carrito" : name.trim();
    }
}
