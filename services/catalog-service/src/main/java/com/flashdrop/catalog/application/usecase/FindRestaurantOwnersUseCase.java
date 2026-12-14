package com.flashdrop.catalog.application.usecase;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.flashdrop.catalog.application.port.outbound.MerchantMemberRepositoryPort;
import com.flashdrop.catalog.domain.model.Restaurant;

/**
 * Dueno de cada local. La propiedad vive en {@code merchant_members} desde que se elimino
 * {@code restaurant.user_id}: un local pertenece a una marca y la marca tiene su dueno.
 */
@Service
public class FindRestaurantOwnersUseCase {

    private final MerchantMemberRepositoryPort merchantMembers;

    public FindRestaurantOwnersUseCase(MerchantMemberRepositoryPort merchantMembers) {
        this.merchantMembers = merchantMembers;
    }

    /** @return dueno por id de local; los locales sin marca o sin dueno no aparecen. */
    public Map<Long, Long> execute(List<Restaurant> restaurants) {
        List<Long> merchantIds = restaurants.stream()
                .map(Restaurant::getMerchantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (merchantIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> ownersByMerchant = merchantMembers.findOwnerUserIds(merchantIds);
        Map<Long, Long> ownersByRestaurant = new HashMap<>();
        for (Restaurant restaurant : restaurants) {
            Long owner = restaurant.getMerchantId() == null ? null : ownersByMerchant.get(restaurant.getMerchantId());
            if (owner != null) {
                ownersByRestaurant.put(restaurant.getId(), owner);
            }
        }
        return ownersByRestaurant;
    }
}
