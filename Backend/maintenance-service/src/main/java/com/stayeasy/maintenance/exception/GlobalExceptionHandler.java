package com.stayeasy.maintenance.exception;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * Gestion globale des erreurs : chaque exception est transformée en JSON propre
 * { timestamp, status, error, message } avec le bon code HTTP.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 404 : demande ou chambre introuvable. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> notFound(ResourceNotFoundException e) {
        return build(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** 400 : requête incorrecte. */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> badRequest(BadRequestException e) {
        return build(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 409 : règle métier non respectée (ex. modifier une demande terminée). */
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> conflict(ConflictException e) {
        return build(HttpStatus.CONFLICT, e.getMessage());
    }

    /** 503 : un autre microservice (Accommodation) ne répond pas. */
    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> unavailable(ServiceUnavailableException e) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** 502 : un autre microservice a répondu, mais sa réponse est illisible. */
    @ExceptionHandler(BadGatewayException.class)
    public ResponseEntity<ErrorResponse> badGateway(BadGatewayException e) {
        return build(HttpStatus.BAD_GATEWAY, e.getMessage());
    }

    /** 400 : un champ ne respecte pas @NotBlank, @NotNull, @Size... */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> validation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " : " + f.getDefaultMessage())
                .reduce((a, b) -> a + " ; " + b).orElse("Données invalides");
        return build(HttpStatus.BAD_REQUEST, msg);
    }

    /** 400 : JSON mal formé ou valeur d'enum inconnue (ex. "type": "PISCINE"). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        String msg = "JSON invalide ou mal formé";
        if (e.getCause() instanceof InvalidFormatException ife
                && ife.getTargetType() != null && ife.getTargetType().isEnum()) {
            String field = ife.getPath().isEmpty() ? "?" : ife.getPath().get(ife.getPath().size() - 1).getFieldName();
            msg = "Valeur '" + ife.getValue() + "' invalide pour le champ " + field
                    + ". Valeurs acceptées : " + Arrays.toString(ife.getTargetType().getEnumConstants());
        }
        return build(HttpStatus.BAD_REQUEST, msg);
    }

    /** 400 : paramètre d'URL invalide (ex. /api/maintenances/status/FINI). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> typeMismatch(MethodArgumentTypeMismatchException e) {
        String msg = "Valeur '" + e.getValue() + "' invalide pour le paramètre " + e.getName();
        Class<?> type = e.getRequiredType();
        if (type != null && type.isEnum()) {
            msg += ". Valeurs acceptées : " + Arrays.toString(type.getEnumConstants());
        }
        return build(HttpStatus.BAD_REQUEST, msg);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
                .body(new ErrorResponse(LocalDateTime.now(), status.value(), status.getReasonPhrase(), message));
    }
}
