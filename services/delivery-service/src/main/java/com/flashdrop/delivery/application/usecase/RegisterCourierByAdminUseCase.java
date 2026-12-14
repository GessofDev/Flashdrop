package com.flashdrop.delivery.application.usecase;

import java.util.Set;

import org.springframework.stereotype.Service;

import com.flashdrop.delivery.application.dto.CreateDeliveryPersonRequest;
import com.flashdrop.delivery.application.dto.DeliveryPersonResponse;
import com.flashdrop.delivery.application.port.inbound.CreateDeliveryPersonUseCase;
import com.flashdrop.delivery.application.port.outbound.UserDirectoryPort;
import com.flashdrop.delivery.domain.exception.CourierRoleMissingException;
import com.flashdrop.delivery.domain.exception.DeliveryUserNotFoundException;

/**
 * Alta de un repartidor por el administrador. A diferencia del alta propia, el id lo escribe una
 * persona: hay que comprobar en auth que el usuario existe y que tiene el rol Repartidor.
 */
@Service
public class RegisterCourierByAdminUseCase {

    private static final String COURIER_ROLE = "Repartidor";

    private final UserDirectoryPort users;
    private final CreateDeliveryPersonUseCase createDeliveryPerson;

    public RegisterCourierByAdminUseCase(UserDirectoryPort users, CreateDeliveryPersonUseCase createDeliveryPerson) {
        this.users = users;
        this.createDeliveryPerson = createDeliveryPerson;
    }

    public DeliveryPersonResponse execute(Long userId, CreateDeliveryPersonRequest request) {
        Set<String> roles = users.findRoles(userId)
                .orElseThrow(() -> new DeliveryUserNotFoundException(userId));
        if (!roles.contains(COURIER_ROLE)) {
            throw new CourierRoleMissingException(userId);
        }
        return createDeliveryPerson.execute(userId, request);
    }
}
