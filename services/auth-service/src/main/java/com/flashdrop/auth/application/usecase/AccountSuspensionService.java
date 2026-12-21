package com.flashdrop.auth.application.usecase;

import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.inbound.AccountSuspensionUseCase;
import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.application.port.outbound.AuditLogger;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.TransactionalRunner;
import com.flashdrop.auth.domain.exception.AccountSuspensionConflictException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.exception.UserNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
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
    private static final Pattern ACTOR_EMAIL = Pattern.compile("^[^\\s\\p{Cntrl}@<>]+@[^\\s\\p{Cntrl}@<>]+\\.[^\\s\\p{Cntrl}@<>]+$");

    private final CredentialStore credentials;
    private final AccountSuspensionLog suspensionLog;
    private final RefreshTokenManager refreshTokens;
    private final TransactionalRunner transaction;
    private final AuditLogger audit;
    private final Clock clock;

    public AccountSuspensionService(CredentialStore credentials,
                                    AccountSuspensionLog suspensionLog, RefreshTokenManager refreshTokens,
                                    TransactionalRunner transaction, AuditLogger audit, Clock clock) {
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
        Instant now = now();
        runAudited("SUSPEND_ACCOUNT", userId, cleanActor, clientIp, () -> {
            if (!credentials.suspend(userId, cleanReason, cleanActor, now)) {
                requireAccount(userId);
                throw AccountSuspensionConflictException.alreadySuspended();
            }
            suspensionLog.record(userId, AccountSuspensionLog.Action.SUSPEND, cleanReason, cleanActor, now);
            refreshTokens.revokeAllForUser(userId);
        });
        // Se devuelve lo que se acaba de guardar: releerlo después del commit podría
        // mostrar el resultado de otra operación simultánea.
        return new SuspensionStatus(userId, true, now, cleanReason, cleanActor);
    }

    @Override
    public SuspensionStatus reactivate(Long userId, String reason, String actor, String clientIp) {
        String cleanReason = reason(reason);
        String cleanActor = actor(actor);
        Instant now = now();
        runAudited("REACTIVATE_ACCOUNT", userId, cleanActor, clientIp, () -> {
            if (!credentials.reactivate(userId)) {
                requireAccount(userId);
                throw AccountSuspensionConflictException.notSuspended();
            }
            suspensionLog.record(userId, AccountSuspensionLog.Action.REACTIVATE, cleanReason, cleanActor, now);
        });
        return notSuspended(userId);
    }

    @Override
    public SuspensionStatus status(Long userId) {
        return credentials.findSuspension(userId)
                .map(s -> new SuspensionStatus(userId, true, s.suspendedAt(), s.reason(), s.actor()))
                .orElseGet(() -> {
                    requireAccount(userId);
                    return notSuspended(userId);
                });
    }

    /** Ejecuta el cambio en una transacción y deja en la auditoría si resultó o no. */
    private void runAudited(String action, Long userId, String actor, String clientIp, Runnable change) {
        String target = String.valueOf(userId);
        try {
            transaction.run(change);
        } catch (UserNotFoundException | AccountSuspensionConflictException e) {
            audit.record(new AuditLogger.AuditEvent(action, actor, "FAIL", clientIp, target));
            throw e;
        }
        audit.record(new AuditLogger.AuditEvent(action, actor, "SUCCESS", clientIp, target));
    }

    /** Distingue "no existe" (404) de "ya estaba en ese estado" (409) cuando no se escribió nada. */
    private void requireAccount(Long userId) {
        if (credentials.findByUserId(userId).isEmpty()) {
            throw new UserNotFoundException("User not found with id: " + userId);
        }
    }

    /** PostgreSQL guarda microsegundos: se trunca para responder la misma hora que queda en la base. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static SuspensionStatus notSuspended(Long userId) {
        return new SuspensionStatus(userId, false, null, null, null);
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
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.length() > MAX_ACTOR || !ACTOR_EMAIL.matcher(value).matches()) {
            throw new InvalidUserException("X-Support-Actor debe ser el correo de quien hace la acción");
        }
        return value;
    }
}
