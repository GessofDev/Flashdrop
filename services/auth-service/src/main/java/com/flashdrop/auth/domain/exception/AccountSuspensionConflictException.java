package com.flashdrop.auth.domain.exception;

/** Suspender una cuenta ya suspendida, o reactivar una que no lo está. */
public class AccountSuspensionConflictException extends DomainException {

    private AccountSuspensionConflictException(String code, String message) {
        super(code, message);
    }

    public static AccountSuspensionConflictException alreadySuspended() {
        return new AccountSuspensionConflictException("ACCOUNT_ALREADY_SUSPENDED", "La cuenta ya está suspendida");
    }

    public static AccountSuspensionConflictException notSuspended() {
        return new AccountSuspensionConflictException("ACCOUNT_NOT_SUSPENDED", "La cuenta no está suspendida");
    }
}
