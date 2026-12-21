package com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa;

import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.entity.AccountSuspensionEventEntity;
import com.flashdrop.auth.infrastructure.adapter.outbound.persistence.jpa.repository.SpringDataAccountSuspensionEventRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Repository
public class JpaAccountSuspensionLogAdapter implements AccountSuspensionLog {

    private final SpringDataAccountSuspensionEventRepository events;

    public JpaAccountSuspensionLogAdapter(SpringDataAccountSuspensionEventRepository events) {
        this.events = events;
    }

    @Override
    @Transactional
    public void record(Long userId, Action action, String reason, String actor, Instant at) {
        events.save(new AccountSuspensionEventEntity(userId, action.name(), reason, actor, at));
    }
}
