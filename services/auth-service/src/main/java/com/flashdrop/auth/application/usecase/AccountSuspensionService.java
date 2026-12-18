package com.flashdrop.auth.application.usecase;

import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.inbound.AccountSuspensionUseCase;
import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.application.port.outbound.AuditLogger;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.TransactionalRunner;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.domain.exception.AccountSuspensionConflictException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.exception.UserNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Suspende y reactiva cuentas a pedido del portal de soporte (por ejemplo, cuando Supervisión
 * bloquea a un repartidor).
 *
 * <p>Suspender corta el acceso por tres lados: el login responde ACCOUNT_SUSPENDED (solo con la
 * contraseña correcta), los refresh tokens quedan revocados y {@code /auth/validate} rechaza los
 * access tokens vigentes. Orders valida cada request contra ese endpoint, así que deja de atender
 * a la cuenta al instante; los servicios que validan la firma localmente la aceptan hasta que
 * vence el access token (15 minutos por defecto).
 */
public class AccountSuspensionService implements AccountSuspensionUseCase {

    private static final int MIN_REASON = 10;
    private static final int MAX_REASON = 500;
    private static final int MAX_ACTOR = 254;
    /** Mismas reglas que el texto del portal: sin marcas ni caracteres de control (salvo saltos de línea y tabulación). */
    private static final Pattern FORBIDDEN_IN_REASON = Pattern.compile("[<>\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");
    private static final Pattern ACTOR_EMAIL = Pattern.compile("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$");

    private final UserRepository users;
    private final CredentialStore credentials;
    private final AccountSuspensionLog suspensionLog;
    private final RefreshTokenManager refreshTokens;
    private final TransactionalRunner transaction;
    private final AuditLogger audit;
    private final Clock clock;

    public AccountSuspensionService(UserRepository users, CredentialStore credentials,
                                    AccountSuspensionLog suspensionLog, RefreshTokenManager refreshTokens,
                                    TransactionalRunner transaction, AuditLogger audit, Clock clock) {
        this.users = users;
        this.credentials = credentials;
        this.suspensionLog = suspensionLog;
        this.refreshTokens = refreshTokens;
        this.transaction = transaction;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public SuspensionStatus suspend(Long userId, String reason, String actor, String clientIp) {
        String cleanReason = reason(reason);
        String cleanActor = actor(actor);
        requireUser(userId);
        Instant now = clock.instant();
        try {
            transaction.run(() -> {
                if (!credentials.suspend(userId, cleanReason, cleanActor, now)) {
                    throw AccountSuspensionConflictException.alreadySuspended();
                }
                suspensionLog.record(userId, AccountSuspensionLog.Action.SUSPEND, cleanReason, cleanActor, now);
                refreshTokens.revokeAllForUser(userId);
            });
        } catch (AccountSuspensionConflictException e) {
            audit.record(new AuditLogger.AuditEvent("SUSPEND_ACCOUNT", cleanActor, "FAIL", clientIp, String.valueOf(userId)));
            throw e;
        }
        audit.record(new AuditLogger.AuditEvent("SUSPEND_ACCOUNT", cleanActor, "SUCCESS", clientIp, String.valueOf(userId)));
        return status(userId);
    }

    @Override
    public SuspensionStatus reactivate(Long userId, String reason, String actor, String clientIp) {
        String cleanReason = reason(reason);
        String cleanActor = actor(actor);
        requireUser(userId);
        Instant now = clock.instant();
        try {
            transaction.run(() -> {
                if (!credentials.reactivate(userId)) {
                    throw AccountSuspensionConflictException.notSuspended();
                }
                suspensionLog.record(userId, AccountSuspensionLog.Action.REACTIVATE, cleanReason, cleanActor, now);
            });
        } catch (AccountSuspensionConflictException e) {
            audit.record(new AuditLogger.AuditEvent("REACTIVATE_ACCOUNT", cleanActor, "FAIL", clientIp, String.valueOf(userId)));
            throw e;
        }
        audit.record(new AuditLogger.AuditEvent("REACTIVATE_ACCOUNT", cleanActor, "SUCCESS", clientIp, String.valueOf(userId)));
        return status(userId);
    }

    @Override
    public SuspensionStatus status(Long userId) {
        requireUser(userId);
        return credentials.findSuspension(userId)
                .map(s -> new SuspensionStatus(userId, true, s.suspendedAt(), s.reason(), s.actor()))
                .orElseGet(() -> new SuspensionStatus(userId, false, null, null, null));
    }

    private void requireUser(Long userId) {
        if (userId == null || users.findById(userId).isEmpty()) {
            throw new UserNotFoundException("User not found with id: " + userId);
        }
    }

    private static String reason(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() < MIN_REASON || value.length() > MAX_REASON) {
            throw new InvalidUserException("El motivo debe tener entre " + MIN_REASON + " y " + MAX_REASON + " caracteres");
        }
        if (FORBIDDEN_IN_REASON.matcher(value).find()) {
            throw new InvalidUserException("El motivo no puede llevar < > ni caracteres de control");
        }
        return value;
    }

    private static String actor(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase();
        if (value.length() > MAX_ACTOR || !ACTOR_EMAIL.matcher(value).matches()) {
            throw new InvalidUserException("X-Support-Actor debe ser el correo de quien hace la acción");
        }
        return value;
    }
}
