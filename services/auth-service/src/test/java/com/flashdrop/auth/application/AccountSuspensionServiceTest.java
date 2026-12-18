package com.flashdrop.auth.application;

import com.flashdrop.auth.application.dto.SuspensionStatus;
import com.flashdrop.auth.application.port.outbound.AccountSuspensionLog;
import com.flashdrop.auth.application.port.outbound.AuditLogger;
import com.flashdrop.auth.application.port.outbound.CredentialStore;
import com.flashdrop.auth.application.port.outbound.TransactionalRunner;
import com.flashdrop.auth.application.port.outbound.UserRepository;
import com.flashdrop.auth.application.usecase.AccountSuspensionService;
import com.flashdrop.auth.application.usecase.RefreshTokenManager;
import com.flashdrop.auth.domain.exception.AccountSuspensionConflictException;
import com.flashdrop.auth.domain.exception.InvalidUserException;
import com.flashdrop.auth.domain.exception.UserNotFoundException;
import com.flashdrop.auth.domain.model.AccountSuspension;
import com.flashdrop.auth.domain.model.User;
import com.flashdrop.auth.domain.valueobject.Email;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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

    private final UserRepository users = mock(UserRepository.class);
    private final CredentialStore credentials = mock(CredentialStore.class);
    private final AccountSuspensionLog suspensionLog = mock(AccountSuspensionLog.class);
    private final RefreshTokenManager refreshTokens = mock(RefreshTokenManager.class);
    private final AuditLogger audit = mock(AuditLogger.class);
    /** Ejecuta el bloque en línea: las reglas de rollback las prueba el test de integración. */
    private final TransactionalRunner tx = Runnable::run;

    private final AccountSuspensionService service = new AccountSuspensionService(
            users, credentials, suspensionLog, refreshTokens, tx, audit, Clock.fixed(AHORA, ZoneOffset.UTC));

    @BeforeEach
    void usuarioExiste() {
        when(users.findById(ID)).thenReturn(Optional.of(new User(ID, new Email("repartidor@flashdrop.cl"), null,
                "Pedro", "Soto", null, null, List.of(), AHORA)));
    }

    @Test
    void suspenderMarcaLaCuentaRegistraElMotivoYRevocaLosRefreshTokens() {
        when(credentials.suspend(ID, MOTIVO, "supervision@gessof.cl", AHORA)).thenReturn(true);
        when(credentials.findSuspension(ID)).thenReturn(Optional.of(
                new AccountSuspension(ID, AHORA, MOTIVO, "supervision@gessof.cl")));

        SuspensionStatus status = service.suspend(ID, "  " + MOTIVO + "  ", ACTOR, "10.0.0.1");

        assertEquals(new SuspensionStatus(ID, true, AHORA, MOTIVO, "supervision@gessof.cl"), status);
        verify(suspensionLog).record(ID, AccountSuspensionLog.Action.SUSPEND, MOTIVO, "supervision@gessof.cl", AHORA);
        verify(refreshTokens).revokeAllForUser(ID);
        ArgumentCaptor<AuditLogger.AuditEvent> event = ArgumentCaptor.forClass(AuditLogger.AuditEvent.class);
        verify(audit).record(event.capture());
        assertEquals(new AuditLogger.AuditEvent("SUSPEND_ACCOUNT", "supervision@gessof.cl", "SUCCESS", "10.0.0.1", "42"),
                event.getValue());
    }

    @Test
    void suspenderUnaCuentaYaSuspendidaDevuelveConflictoSinTocarTokensNiBitacora() {
        when(credentials.suspend(any(), anyString(), anyString(), any())).thenReturn(false);

        AccountSuspensionConflictException error = assertThrows(AccountSuspensionConflictException.class,
                () -> service.suspend(ID, MOTIVO, ACTOR, null));

        assertEquals("ACCOUNT_ALREADY_SUSPENDED", error.code());
        verifyNoInteractions(suspensionLog, refreshTokens);
        verify(audit).record(argThat(e -> e.action().equals("SUSPEND_ACCOUNT") && e.result().equals("FAIL")));
    }

    @Test
    void reactivarQuitaLaSuspensionYLaRegistra() {
        when(credentials.reactivate(ID)).thenReturn(true);
        when(credentials.findSuspension(ID)).thenReturn(Optional.empty());

        SuspensionStatus status = service.reactivate(ID, "Revisado con el repartidor, vuelve a operar", ACTOR, null);

        assertEquals(new SuspensionStatus(ID, false, null, null, null), status);
        verify(suspensionLog).record(ID, AccountSuspensionLog.Action.REACTIVATE,
                "Revisado con el repartidor, vuelve a operar", "supervision@gessof.cl", AHORA);
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void reactivarUnaCuentaNoSuspendidaDevuelveConflicto() {
        when(credentials.reactivate(ID)).thenReturn(false);

        AccountSuspensionConflictException error = assertThrows(AccountSuspensionConflictException.class,
                () -> service.reactivate(ID, MOTIVO, ACTOR, null));

        assertEquals("ACCOUNT_NOT_SUSPENDED", error.code());
        verifyNoInteractions(suspensionLog);
    }

    @Test
    void unUsuarioInexistenteDevuelve404SinEscribirNada() {
        when(users.findById(99L)).thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> service.suspend(99L, MOTIVO, ACTOR, null));
        assertThrows(UserNotFoundException.class, () -> service.status(99L));
        verify(credentials, never()).suspend(any(), any(), any(), any());
    }

    @Test
    void elMotivoYElActorSeValidanAntesDeEscribir() {
        for (String motivo : new String[] {null, "corto", "x".repeat(501), "Bloqueado por <script>", "con\u0007control"}) {
            assertThrows(InvalidUserException.class, () -> service.suspend(ID, motivo, ACTOR, null), String.valueOf(motivo));
        }
        for (String actor : new String[] {null, "", "sin-arroba", "dos @espacios.cl", "a@b"}) {
            assertThrows(InvalidUserException.class, () -> service.suspend(ID, MOTIVO, actor, null), String.valueOf(actor));
        }
        // Saltos de línea y tildes sí se aceptan.
        when(credentials.suspend(any(), anyString(), anyString(), any())).thenReturn(true);
        assertDoesNotThrow(() -> service.suspend(ID, "Reclamo del cliente:\nentregó el pedido equivocado", ACTOR, null));
        verify(credentials, times(1)).suspend(any(), any(), any(), any());
    }

    @Test
    void elEstadoDeUnaCuentaSinSuspensionVaVacio() {
        when(credentials.findSuspension(ID)).thenReturn(Optional.empty());
        assertEquals(new SuspensionStatus(ID, false, null, null, null), service.status(ID));
    }
}
