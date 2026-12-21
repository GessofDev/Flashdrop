package com.flashdrop.delivery.application.port.outbound;

import com.flashdrop.delivery.domain.model.DeliveryPerson;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryPersonRepository {

    Optional<DeliveryPerson> findById(Long id);

    Optional<DeliveryPerson> findByUserId(String userId);

    /** Todos los repartidores registrados. Lo usa el pull de promedios de calificacion. */
    List<DeliveryPerson> findAll();

    DeliveryPerson save(DeliveryPerson deliveryPerson);

    boolean existsByUserId(String userId);

    /** Elimina el perfil del repartidor. Devuelve false si no existia (idempotente). */
    boolean deleteByUserId(String userId);

    PagedResult<SupportDeliveryPersonView> findSupportPage(int page, int size);

    PagedResult<SupportDeliveryPersonView> findSupportPageByUserIds(Collection<String> userIds, int page, int size);

    Optional<SupportDeliveryPersonView> findSupportById(Long id);

    Optional<SupportDeliveryPersonView> findSupportByIdForUpdate(Long id);

    void updateActive(Long id, boolean active);
}