package com.flashdrop.auth.application.port.outbound;

import com.flashdrop.auth.domain.model.AccountSuspension;
import com.flashdrop.auth.domain.model.Credentials;

import java.time.Instant;
import java.util.Optional;

public interface CredentialStore {
    void save(Credentials credentials);
    Optional<Credentials> findByLogin(String login);
    Optional<Credentials> findByUserId(Long userId);
    boolean existsByLogin(String login);
    void updatePassword(Long userId, String passwordHash);
    void updateLogin(Long userId, String newLogin);

    /** Habilita o inhabilita el acceso de la cuenta (login.status). */
    void setActive(Long userId, boolean active);

    /** false si la cuenta esta inhabilitada o ya no existe. */
    boolean isActive(Long userId);

    /**
     * true si soporte suspendió la cuenta. Es independiente de {@link #isActive}:
     * status marca la eliminación de la cuenta; la suspensión va en columnas propias.
     */
    boolean isSuspended(Long userId);

    /** Suspensión vigente, o vacío si la cuenta no está suspendida o no existe. */
    Optional<AccountSuspension> findSuspension(Long userId);

    /**
     * Marca la suspensión solo si la cuenta existe y no estaba suspendida.
     *
     * @return false si no había credenciales o ya estaba suspendida (no escribe nada)
     */
    boolean suspend(Long userId, String reason, String actor, Instant at);

    /**
     * Quita la suspensión solo si estaba suspendida.
     *
     * @return false si no estaba suspendida (no escribe nada)
     */
    boolean reactivate(Long userId);
}
