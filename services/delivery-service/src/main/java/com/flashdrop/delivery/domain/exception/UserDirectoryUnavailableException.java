package com.flashdrop.delivery.domain.exception;

/** No se pudo consultar auth; nunca se crea un perfil sin verificar el usuario (503). */
public class UserDirectoryUnavailableException extends RuntimeException {

    public UserDirectoryUnavailableException(Throwable cause) {
        super("No se pudo verificar el usuario. Intenta de nuevo en unos minutos.", cause);
    }
}
