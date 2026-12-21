package com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.jpa.repository.JpaRepository;

import com.flashdrop.catalog.infrastructure.adapter.outbound.persistence.jpa.entity.RestaurantEntity;

public interface SpringDataRestaurantRepository extends JpaRepository<RestaurantEntity, Long> {

    List<RestaurantEntity> findAllByOrderByNameAsc();

    List<RestaurantEntity> findByMerchantIdIn(Collection<Long> merchantIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RestaurantEntity r where r.id = :id")
    Optional<RestaurantEntity> findForSupportUpdate(@Param("id") Long id);

    @Query("""
            select r from RestaurantEntity r
            where locate(:q, lower(r.name)) > 0
               or cast(r.id as string) = :q
            order by r.name, r.id
            """)
    Page<RestaurantEntity> searchSupport(@Param("q") String query, Pageable pageable);
}
