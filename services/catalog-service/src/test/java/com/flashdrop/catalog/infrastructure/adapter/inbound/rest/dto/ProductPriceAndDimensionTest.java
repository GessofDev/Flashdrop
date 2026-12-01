package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import com.flashdrop.catalog.application.port.outbound.ProductRepositoryPort;
import com.flashdrop.catalog.application.usecase.OwnerDeleteProductUseCase;
import com.flashdrop.catalog.domain.model.Product;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QA del comercio: D-01 (precios con decimales, lado del servidor) y D-08 (dimension del producto). */
class ProductPriceAndDimensionTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    /** Errores de precio de los cuatro formularios que lo reciben. */
    private long erroresDePrecio(String valor) {
        BigDecimal price = new BigDecimal(valor);
        Object[] peticiones = {
                new OwnerCreateProductRequest(1L, "Pizza", null, price, null, true, null),
                new OwnerUpdateProductRequest(1L, "Pizza", null, price, null, true, null),
                new CreateProductRequest(1L, 2L, "Pizza", null, price, null, true),
                new UpdateProductRequest(null, null, null, null, price, null, null, null)
        };
        long total = 0;
        for (Object peticion : peticiones) {
            total += validator.validate(peticion).stream()
                    .filter(v -> v.getPropertyPath().toString().equals("price"))
                    .count();
        }
        return total;
    }

    /** 6.8 es lo que se guardaba al escribir "6.800". */
    @ParameterizedTest
    @ValueSource(strings = {"6.8", "1500.50", "0.5"})
    void rechazaPreciosConDecimales(String valor) {
        assertThat(erroresDePrecio(valor)).isEqualTo(4);
    }

    /** La app instalada envia 1500.0 al editar: tiene que seguir entrando. */
    @ParameterizedTest
    @ValueSource(strings = {"6800", "1500.0", "10990.00", "1E+3"})
    void aceptaPesosEnteros(String valor) {
        assertThat(erroresDePrecio(valor)).isZero();
    }

    /** D-22: por defecto el maximo es 10.000.000. */
    @Test
    void respetaElPrecioMaximoPorDefecto() {
        assertThat(erroresDePrecio("10000000")).isZero();
        assertThat(erroresDePrecio("10000001")).isEqualTo(4);
        assertThat(erroresDePrecio("99999999999")).isEqualTo(4);
    }

    /** El maximo es un parametro: Spring lo inyecta en el validador. */
    @Test
    void tomaElPrecioMaximoDeLaConfiguracion() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                    "test", java.util.Map.of("catalog.product.max-price", "5000")));
            context.registerBean(org.springframework.context.support.PropertySourcesPlaceholderConfigurer.class);
            context.registerBean(org.springframework.validation.beanvalidation.LocalValidatorFactoryBean.class);
            context.refresh();
            Validator configured = context.getBean(
                    org.springframework.validation.beanvalidation.LocalValidatorFactoryBean.class);

            assertThat(configured.validate(new UpdateProductRequest(null, null, null, null,
                    new BigDecimal("5000"), null, null, null))).isEmpty();
            assertThat(configured.validate(new UpdateProductRequest(null, null, null, null,
                    new BigDecimal("5001"), null, null, null))).hasSize(1);
        }
    }

    private static Product producto(Integer dimension) {
        return new Product(5L, 1L, 2L, "Pizza", "Queso", new com.flashdrop.catalog.domain.valueobjects.Money(
                new BigDecimal("9990")), null, true, dimension);
    }

    @Test
    void laRespuestaIncluyeLaDimension() {
        assertThat(ProductResponse.fromDomain(producto(7)).dimension()).isEqualTo(7);
        assertThat(ProductResponse.fromDomain(producto(null)).dimension()).isNull();
    }

    @Test
    void desactivarConservaLaDimension() {
        ProductRepositoryPort repository = mock(ProductRepositoryPort.class);
        when(repository.findById(5L)).thenReturn(Optional.of(producto(7)));

        new OwnerDeleteProductUseCase(repository).execute(2L, 5L);

        ArgumentCaptor<Product> guardado = ArgumentCaptor.forClass(Product.class);
        verify(repository).update(guardado.capture());
        assertThat(guardado.getValue().isAvailable()).isFalse();
        assertThat(guardado.getValue().getDimension()).isEqualTo(7);
    }
}
