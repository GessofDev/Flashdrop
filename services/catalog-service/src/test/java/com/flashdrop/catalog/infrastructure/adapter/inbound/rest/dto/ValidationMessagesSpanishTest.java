package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Los mensajes de validacion que ve la tienda llegan en espanol, sea cual sea el idioma de la maquina. */
class ValidationMessagesSpanishTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private Locale previous;

    @BeforeEach
    void useEnglishMachine() {
        previous = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(previous);
    }


    @Test
    void validate_productoSinCategoriaYConPrecioCero_mensajesEnEspanol() {
        OwnerCreateProductRequest request = new OwnerCreateProductRequest(
                null, "Pizza", null, BigDecimal.ZERO, null, null, null);

        List<String> messages = validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .sorted()
                .toList();

        assertTrue(messages.contains("categoryId: es obligatorio"), messages.toString());
        assertTrue(messages.contains("price: debe ser mayor a 0"), messages.toString());
        assertTrue(messages.stream().noneMatch(m -> m.contains("must")), messages.toString());
    }

    @Test
    void validate_nombreVacio_mensajeEnEspanol() {
        OwnerCreateProductRequest request = new OwnerCreateProductRequest(
                1L, " ", null, BigDecimal.TEN, null, null, null);

        List<String> messages = validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .toList();

        assertEquals(List.of("name: no puede estar vac\u00edo"), messages);
    }
}
