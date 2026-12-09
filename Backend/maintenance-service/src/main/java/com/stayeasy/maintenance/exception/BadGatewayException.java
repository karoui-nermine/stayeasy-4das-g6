package com.stayeasy.maintenance.exception;

/** Réponse d'un autre microservice illisible (JSON impossible à convertir en DTO) -> 502 */
public class BadGatewayException extends RuntimeException {
    public BadGatewayException(String message) {
        super(message);
    }
}
