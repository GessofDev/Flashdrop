package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * El precio va en pesos chilenos, sin decimales. Acepta 1500 y 1500.0 (asi lo envia la app al editar); rechaza 6.8,
 * que es lo que resulta de escribir "6.800" como si el punto fuera decimal.
 */
@Documented
@Constraint(validatedBy = WholePesosValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface WholePesos {

    String message() default "El precio debe ser en pesos, sin decimales ni puntos de miles";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
