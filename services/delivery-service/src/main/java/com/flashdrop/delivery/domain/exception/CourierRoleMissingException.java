package com.flashdrop.delivery.domain.exception;

/** El usuario existe pero no tiene el rol Repartidor: su perfil no podria tomar pedidos (409). */
public class CourierRoleMissingException extends RuntimeException {

    public CourierRoleMissingException(Long userId) {
        super("El usuario " + userId + " no tiene el rol Repartidor. Asígnaselo antes de crear su perfil.");
    }
}
