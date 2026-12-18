package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.repository;

import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity.AccountSuspensionEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SpringDataAccountSuspensionEventRepository extends JpaRepository<AccountSuspensionEventEntity, Long> {
    List<AccountSuspensionEventEntity> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
}
