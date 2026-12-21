package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.repository;

import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SpringDataUserRepository extends JpaRepository<UserEntity, Long> {
    Optional<UserEntity> findByEmail(String email);
    boolean existsByEmail(String email);
    List<UserEntity> findByIdIn(List<Long> ids);

    /** Fila de la búsqueda por nombre: solo id, nombre y apellido. */
    interface NameRow {
        Long getId();
        String getName();
        String getLastName();
    }

    /** Busca el patrón (ya en minúsculas y con % _ \\ escapados) dentro de "nombre apellido". */
    @Query(value = "select u.id as id, u.name as name, u.last_name as \"lastName\" from users u "
            + "where lower(coalesce(u.name, '') || ' ' || coalesce(u.last_name, '')) like :pattern escape '\\' "
            + "order by u.name, u.last_name, u.id limit :limit",
            nativeQuery = true)
    List<NameRow> searchByName(@Param("pattern") String pattern, @Param("limit") int limit);

    /** Igual que {@link #searchByName}, solo entre quienes tienen el rol indicado. */
    @Query(value = "select u.id as id, u.name as name, u.last_name as \"lastName\" from users u "
            + "where lower(coalesce(u.name, '') || ' ' || coalesce(u.last_name, '')) like :pattern escape '\\' "
            + "and exists (select 1 from user_has_roles ur join roles r on r.id = ur.id_rol "
            + "where ur.id_user = u.id and r.name = :role) "
            + "order by u.name, u.last_name, u.id limit :limit",
            nativeQuery = true)
    List<NameRow> searchByNameAndRole(@Param("pattern") String pattern, @Param("role") String role,
                                      @Param("limit") int limit);

    /**
     * Cambia solo la columna email. Reescribir la fila completa desde una
     * instantanea vieja pisaria un perfil editado en paralelo.
     */
    @Modifying
    @Query(value = "update users set email = :email, updated_at = now() where id = :id",
            nativeQuery = true)
    int updateEmail(@Param("id") Long id, @Param("email") String email);
}
