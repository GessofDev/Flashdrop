package com.flashdrop.auth.application;

import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.application.port.outbound.AuditLogger;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.TransactionalRunner;
import com.flashdrop.auth.application.usecase.AccountSuspensionService;
import com.flashdrop.auth.application.usecase.RefreshTokenManager;
import com.flashdrop.auth.domain.exception.AccountSuspensionConflictException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.exception.UserNotFoundException;
import com.flashdrop.auth.domain.model.AccountSuspension;
import com.flashdrop.auth.domain.model.Credentials;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AccountSuspensionServiceTest {

    private static final Long ID = 42L;
    private static final Instant AHORA = Instant.parse("2026-12-18T15:00:00Z");
    private static final String MOTIVO = "Tres entregas fallidas sin justificar esta semana";
    private static final String ACTOR = "Supervision@GESSOF.cl";

    private final CredentialStore credentials = mock(CredentialStore.class);
    private final AccountSuspensionLog suspensionLog = mock(AccountSuspensionLog.class);
    private final RefreshTokenManager refreshTokens = mock(RefreshTokenManager.class);
    private final AuditLogger audit = mock(AuditLogger.class);
    /** Ejecuta el bloque en línea: las reglas de rollback las prueba el test de integración. */
    private final TransactionalRunner tx = Runnable::run;

    private final AccountSuspensionService service = new AccountSuspensionService(
            credentials, suspensionLog, refreshTokens, tx, audit, Clock.fixed(AHORA.plusNanos(789), ZoneOffset.UTC));

    @BeforeEach
    void cuentaExiste() {
        when(credentials.findByUserId(ID)).thenReturn(Optional.of(
                new Credentials(1L, ID, "repartidor@flashdrop.cl", "hash", "ACTIVE")));
    }

    @Test
    void suspend_activeAccount_marksItLogsReasonAndRevokesRefreshTokens() {
        when(credentials.suspend(ID, MOTIVO, "supervision@gessof.cl", AHORA)).thenReturn(true);

        SuspensionStatus status = service.suspend(ID, "  " + MOTIVO + "  ", ACTOR, "10.0.0.1");

        // La hora va truncada a microsegundos, como la guarda PostgreSQL, y no se relee después del commit.
        assertEquals(new SuspensionStatus(ID, true, AHORA, MOTIVO, "supervision@gessof.cl"), status);
        verify(credentials, never()).findSuspension(any());
        verify(suspensionLog).record(ID, AccountSuspensionLog.Action.SUSPEND, MOTIVO, "supervision@gessof.cl", AHORA);
        verify(refreshTokens).revokeAllForUser(ID);
        ArgumentCaptor<AuditLogger.AuditEvent> event = ArgumentCaptor.forClass(AuditLogger.AuditEvent.class);
        verify(audit).record(event.capture());
        assertEquals(new AuditLogger.AuditEvent("SUSPEND_ACCOUNT", "supervision@gessof.cl", "SUCCESS", "10.0.0.1", "42"),
                event.getValue());
    }

    @Test
    void suspend_alreadySuspendedAccount_throwsConflictWithoutTouchingTokensOrLog() {
        when(credentials.suspend(any(), anyString(), anyString(), any())).thenReturn(false);

        AccountSuspensionConflictException error = assertThrows(AccountSuspensionConflictException.class,
                () -> service.suspend(ID, MOTIVO, ACTOR, null));

        assertEquals("ACCOUNT_ALREADY_SUSPENDED", error.code());
        verifyNoInteractions(suspensionLog, refreshTokens);
        verify(audit).record(argThat(e -> e.action().equals("SUSPEND_ACCOUNT") && e.result().equals("FAIL")));
    }

    @Test
    void reactivate_suspendedAccount_clearsSuspensionAndLogsIt() {
        when(credentials.reactivate(ID)).thenReturn(true);

        SuspensionStatus status = service.reactivate(ID, "Revisado con el repartidor, vuelve a operar", ACTOR, null);

        assertEquals(new SuspensionStatus(ID, false, null, null, null), status);
        verify(suspensionLog).record(ID, AccountSuspensionLog.Action.REACTIVATE,
                "Revisado con el repartidor, vuelve a operar", "supervision@gessof.cl", AHORA);
        verifyNoInteractions(refreshTokens);
        verify(credentials, never()).findSuspension(any());
    }

    @Test
    void reactivate_notSuspendedAccount_throwsConflict() {
        when(credentials.reactivate(ID)).thenReturn(false);

        AccountSuspensionConflictException error = assertThrows(AccountSuspensionConflictException.class,
                () -> service.reactivate(ID, MOTIVO, ACTOR, null));

        assertEquals("ACCOUNT_NOT_SUSPENDED", error.code());
        verifyNoInteractions(suspensionLog);
    }

    @Test
    void suspendReactivateAndStatus_missingAccount_throwUserNotFoundWithoutWriting() {
        // El UPDATE no toca filas porque la cuenta no existe (o se eliminó justo antes): 404, no 409.
        when(credentials.findByUserId(99L)).thenReturn(Optional.empty());
        when(credentials.findSuspension(99L)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> service.suspend(99L, MOTIVO, ACTOR, null));
        assertThrows(UserNotFoundException.class, () -> service.reactivate(99L, MOTIVO, ACTOR, null));
        assertThrows(UserNotFoundException.class, () -> service.status(99L));
        verifyNoInteractions(suspensionLog, refreshTokens);
        verify(audit, times(2)).record(argThat(e -> e.result().equals("FAIL") && e.target().equals("99")));
    }

    @Test
    void suspend_invalidReasonOrActor_throwsValidationBeforeWriting() {
        for (String motivo : new String[] {null, "corto", "x".repeat(501), "Bloqueado por <script>", "con\u0007control"}) {
            assertThrows(InvalidUserException.class, () -> service.suspend(ID, motivo, ACTOR, null), String.valueOf(motivo));
        }
        for (String actor : new String[] {null, "", "sin-arroba", "dos @espacios.cl", "a@b", "con\u0007control@gessof.cl"}) {
            assertThrows(InvalidUserException.class, () -> service.suspend(ID, MOTIVO, actor, null), String.valueOf(actor));
        }
        // Saltos de línea y tildes sí se aceptan.
        when(credentials.suspend(any(), anyString(), anyString(), any())).thenReturn(true);
        assertDoesNotThrow(() -> service.suspend(ID, "Reclamo del cliente:\nentregó el pedido equivocado", ACTOR, null));
        verify(credentials, times(1)).suspend(any(), any(), any(), any());
    }

    @Test
    void status_notSuspendedAccount_returnsEmptyDetails() {
        when(credentials.findSuspension(ID)).thenReturn(Optional.empty());
        assertEquals(new SuspensionStatus(ID, false, null, null, null), service.status(ID));
    }

    @Test
    void status_suspendedAccount_returnsReasonActorAndDate() {
        when(credentials.findSuspension(ID)).thenReturn(Optional.of(
                new AccountSuspension(ID, AHORA, MOTIVO, "supervision@gessof.cl")));
        assertEquals(new SuspensionStatus(ID, true, AHORA, MOTIVO, "supervision@gessof.cl"), service.status(ID));
    }
}
