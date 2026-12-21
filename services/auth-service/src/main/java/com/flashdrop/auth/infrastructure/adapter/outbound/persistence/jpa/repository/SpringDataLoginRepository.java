package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.repository;

import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity.LoginEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface SpringDataLoginRepository extends JpaRepository<LoginEntity, Long> {
    Optional<LoginEntity> findByLogin(String login);

    Optional<LoginEntity> findByUserId(Long userId);

    boolean existsByLogin(String login);

    boolean existsByUserIdAndStatusAndSuspendedAtIsNull(Long userId, Integer status);

    /** Solo escribe si no estaba suspendida: dos suspensiones simultáneas no se pisan. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update login set suspended_at = :at, suspended_reason = :reason, suspended_by = :actor, "
            + "updated_at = now() where id_users = :userId and suspended_at is null",
            nativeQuery = true)
    int suspend(@Param("userId") Long userId, @Param("reason") String reason,
                @Param("actor") String actor, @Param("at") Instant at);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update login set suspended_at = null, suspended_reason = null, suspended_by = null, "
            + "updated_at = now() where id_users = :userId and suspended_at is not null",
            nativeQuery = true)
    int reactivate(@Param("userId") Long userId);

    @Modifying
    @Query(value = "update login set status = :status, updated_at = now() where id_users = :userId",
            nativeQuery = true)
    int updateStatus(@Param("userId") Long userId, @Param("status") int status);

    @Modifying
    @Query(value = "update login set password = :hash, updated_at = now() where id_users = :userId",
            nativeQuery = true)
    int updatePassword(@Param("userId") Long userId, @Param("hash") String hash);

    @Modifying
    @Query(value = "update login set login = :newLogin, updated_at = now() where id_users = :userId",
            nativeQuery = true)
    int updateLogin(@Param("userId") Long userId, @Param("newLogin") String newLogin);
}
