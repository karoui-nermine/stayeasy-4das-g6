package com.stayeasy.colocation.exception;

/**
 * Exception déclenchée lorsque le service distant renvoie une réponse invalide
 * ou une erreur inattendue (HTTP 502).
 */
public class BadGatewayException extends RuntimeException {

    public BadGatewayException(String message) {
        super(message);
    }
}
