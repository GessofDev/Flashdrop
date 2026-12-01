package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;

/** Spring crea el validador e inyecta el maximo; sin Spring (pruebas unitarias) vale el de por defecto. */
public class MaxPriceValidator implements ConstraintValidator<MaxPrice, BigDecimal> {

    @Value("${catalog.product.max-price:10000000}")
    private BigDecimal maxPrice = new BigDecimal("10000000");

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        return value == null || value.compareTo(maxPrice) <= 0;
    }
}
