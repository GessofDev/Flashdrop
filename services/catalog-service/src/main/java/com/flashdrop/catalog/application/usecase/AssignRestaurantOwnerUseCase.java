package com.flashdrop.catalog.application.usecase;

import java.util.List;

import org.springframework.stereotype.Service;

import com.flashdrop.catalog.application.port.outbound.MerchantMemberRepositoryPort;
import com.flashdrop.catalog.application.port.outbound.MerchantRepositoryPort;
import com.flashdrop.catalog.application.port.outbound.RestaurantRepositoryPort;
import com.flashdrop.catalog.domain.exception.OwnerAlreadyAssignedException;
import com.flashdrop.catalog.domain.exception.ResourceNotFoundException;
import com.flashdrop.catalog.domain.model.MerchantRole;
import com.flashdrop.catalog.domain.model.Restaurant;

@Service
public class AssignRestaurantOwnerUseCase {

    private final RestaurantRepositoryPort restaurants;
    private final MerchantRepositoryPort merchants;
    private final MerchantMemberRepositoryPort merchantMembers;

    public AssignRestaurantOwnerUseCase(
            RestaurantRepositoryPort restaurants,
            MerchantRepositoryPort merchants,
            MerchantMemberRepositoryPort merchantMembers
    ) {
        this.restaurants = restaurants;
        this.merchants = merchants;
        this.merchantMembers = merchantMembers;
    }

    /**
     * Asignacion desde el panel de administracion. Ser dueno es de la marca, no del local: sumar
     * a otra persona le entregaria todos sus locales, asi que con otro dueno ya puesto se rechaza
     * sin tocar nada. La operacion interna ({@link #execute}) si puede sumar codueños.
     */
    public Restaurant executeUnlessOwnedByAnother(Long restaurantId, Long userId) {
        if (restaurantId != null && userId != null) {
            restaurants.findById(restaurantId)
                    .map(Restaurant::getMerchantId)
                    .map(merchantId -> merchantMembers.findOwnerUserIds(List.of(merchantId)).get(merchantId))
                    .filter(currentOwner -> !currentOwner.equals(userId))
                    .ifPresent(currentOwner -> {
                        throw new OwnerAlreadyAssignedException("El local ya tiene dueño (usuario "
                                + currentOwner + "). Para cambiarlo hay que traspasar la marca.");
                    });
        }
        return execute(restaurantId, userId);
    }

    public Restaurant execute(Long restaurantId, Long userId) {
        if (restaurantId == null || restaurantId <= 0 || userId == null || userId <= 0) {
            throw new IllegalArgumentException("restaurantId y userId deben ser positivos");
        }

        Restaurant restaurant = restaurants.findById(restaurantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe el local " + restaurantId));

        if (restaurant.getMerchantId() != null) {
            merchantMembers.addMember(restaurant.getMerchantId(), userId, MerchantRole.DUEÑO);
            return restaurant;
        }
        Long merchantId = MerchantOwnershipSupport.resolveOrCreateMerchantId(
                merchants, merchantMembers, userId, restaurant.getName());
        return restaurants.assignMerchant(restaurant.getId(), merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("No existe el local " + restaurantId));
    }
}
