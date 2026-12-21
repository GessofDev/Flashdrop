package com.flashdrop.auth.domain.model;

/**
 * Credenciales de acceso. Nunca salen del servicio: el passwordHash
 * jamás se expone en una respuesta.
 *
 * @param suspended suspendida por soporte; independiente de status, que marca la eliminación
 */
public record Credentials(Long id, Long userId, String login, String passwordHash, String status,
                          boolean suspended) {

    /** Credenciales sin suspensión: es como nace toda cuenta. */
    public Credentials(Long id, Long userId, String login, String passwordHash, String status) {
        this(id, userId, login, passwordHash, status, false);
    }

    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }
}
