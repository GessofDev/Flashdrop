package com.flashdrop.catalog.infrastructure.adapter.inbound.rest.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Payload for a DUEÑO creating a new store inside their merchant group. */
public record CreateMyStoreRequest(
        @NotBlank(message = "El nombre es obligatorio") @Size(max = 255) String name,
        @Size(max = 255) String address,
        @DecimalMin(value = "-90.0", message = "La latitud debe estar entre -90 y 90")
        @DecimalMax(value = "90.0", message = "La latitud debe estar entre -90 y 90")
        BigDecimal latitude,
        @DecimalMin(value = "-180.0", message = "La longitud debe estar entre -180 y 180")
        @DecimalMax(value = "180.0", message = "La longitud debe estar entre -180 y 180")
        BigDecimal longitude,
        @DecimalMin(value = "0.5", message = "El radio de despacho debe estar entre 0,5 y 50 km")
        @DecimalMax(value = "50.0", message = "El radio de despacho debe estar entre 0,5 y 50 km")
        @Digits(integer = 2, fraction = 2, message = "El radio de despacho admite hasta 2 decimales")
        BigDecimal deliveryRadiusKm
) {
    public CreateMyStoreRequest(String name, String address) {
        this(name, address, null, null, null);
    }
}
