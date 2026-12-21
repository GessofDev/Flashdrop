package com.flashdrop.auth.domain.exception;

/**
 * La cuenta está suspendida por soporte.
 *
 * <p>El login solo la lanza cuando la contraseña es correcta: con una clave
 * incorrecta se mantiene el {@link InvalidCredentialsException} genérico, así
 * quien no conoce la contraseña no puede averiguar qué cuentas existen ni cuáles
 * están suspendidas (S-07).
 */
public class AccountSuspendedException extends DomainException {
    public AccountSuspendedException() {
        super("ACCOUNT_SUSPENDED", "Tu cuenta está suspendida, contacta a soporte");
    }
}
