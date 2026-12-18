package com.flashdrop.auth.application.dto;

/** Resultado de la búsqueda de usuarios: solo lo necesario para mostrar y filtrar, sin datos de contacto. */
public record InternalUserSummary(Long id, String name, String lastName) {
}
