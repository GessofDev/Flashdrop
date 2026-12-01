package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Precio maximo de un producto, configurable con {@code catalog.product.max-price}. */
@Documented
@Constraint(validatedBy = MaxPriceValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxPrice {

    String message() default "El precio supera el maximo permitido";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
