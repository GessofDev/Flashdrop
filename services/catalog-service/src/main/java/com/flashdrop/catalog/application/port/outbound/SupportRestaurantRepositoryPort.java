package com.flashdrop.catalog.application.port.outbound;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.flashdrop.catalog.domain.model.Restaurant;
import com.flashdrop.catalog.domain.model.RestaurantPauseEvent;
import com.flashdrop.catalog.domain.model.RestaurantSearchPage;

public interface SupportRestaurantRepositoryPort {
    RestaurantSearchPage search(String query, int page, int size);
    Optional<Restaurant> findForUpdate(Long id);
    Optional<RestaurantPauseEvent> findOperationForUpdate(UUID key);
    void updatePause(Long id, LocalDateTime until, String reason);
    void record(RestaurantPauseEvent event);
    List<RestaurantPauseEvent> history(Long id);
}
