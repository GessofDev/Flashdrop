package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;

public class WholePesosValidator implements ConstraintValidator<WholePesos, BigDecimal> {

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        // Que sea obligatorio lo decide @NotNull.
        return value == null || value.stripTrailingZeros().scale() <= 0;
    }
}
