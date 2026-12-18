package com.flashdrop.auth.application.port.inbound;

import com.flashdrop.auth.application.dto.SuspensionStatus;

/** Suspensión y reactivación de cuentas desde el portal de soporte. */
public interface AccountSuspensionUseCase {

    /**
     * Suspende la cuenta: el login responde ACCOUNT_SUSPENDED, se revocan sus refresh tokens y
     * /auth/validate rechaza sus access tokens desde ese momento.
     *
     * @param actor quien suspende (X-Support-Actor)
     */
    SuspensionStatus suspend(Long userId, String reason, String actor, String clientIp);

    SuspensionStatus reactivate(Long userId, String reason, String actor, String clientIp);

    SuspensionStatus status(Long userId);
}
