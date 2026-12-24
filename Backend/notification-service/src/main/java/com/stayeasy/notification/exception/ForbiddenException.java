package com.stayeasy.notification.exception;

/** Accès refusé (403) : la notification appartient à un autre utilisateur. */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
