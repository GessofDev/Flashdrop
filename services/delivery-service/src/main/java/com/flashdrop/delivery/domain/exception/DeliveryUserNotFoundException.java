package com.flashdrop.delivery.domain.exception;

/** El usuario al que se le quiere crear el perfil de repartidor no existe en auth (404). */
public class DeliveryUserNotFoundException extends RuntimeException {

    public DeliveryUserNotFoundException(Long userId) {
        super("El usuario " + userId + " no existe");
    }
}
