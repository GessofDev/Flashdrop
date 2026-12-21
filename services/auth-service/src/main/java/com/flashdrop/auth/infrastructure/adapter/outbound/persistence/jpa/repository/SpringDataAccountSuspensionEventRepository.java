package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.repository;

import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity.AccountSuspensionEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataAccountSuspensionEventRepository extends JpaRepository<AccountSuspensionEventEntity, Long> {
}
