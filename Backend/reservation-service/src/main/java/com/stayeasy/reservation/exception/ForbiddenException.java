package com.stayeasy.reservation.exception;

/** Accès refusé (403) */
public class ForbiddenException extends RuntimeException {
    public ForbiddenException(String message) {
        super(message);
    }
}
