package com.flashdrop.auth.application.port.outbound;

import java.time.Instant;

/** Bitácora de suspensiones y reactivaciones de cuentas (tabla account_suspension_events). */
public interface AccountSuspensionLog {

    enum Action { SUSPEND, REACTIVATE }

    void record(Long userId, Action action, String reason, String actor, Instant at);
}
