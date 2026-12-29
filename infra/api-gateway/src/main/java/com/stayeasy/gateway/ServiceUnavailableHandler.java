package com.stayeasy.gateway;

import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Service arrêté : il n'est plus dans Eureka, ou son adresse y est encore mais ne répond plus.
 * Dans les deux cas la Gateway répond 503 avec un message clair, au lieu d'une erreur 500.
 */
@Component
@Order(-2) // avant le gestionnaire d'erreurs de Spring Boot (-1)
public class ServiceUnavailableHandler implements WebExceptionHandler {

    private static final String BODY = """
            {"type":"about:blank","title":"Service Unavailable","status":503,\
            "detail":"Ce service est momentanément arrêté. Réessayez dans un instant.",\
            "message":"Ce service est momentanément arrêté. Réessayez dans un instant."}""";

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        ServerHttpResponse response = exchange.getResponse();
        // IOException : connexion refusée, adresse introuvable ou délai dépassé
        if (response.isCommitted() || !(error instanceof IOException || error instanceof NotFoundException)) {
            return Mono.error(error);
        }
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(BODY.getBytes(StandardCharsets.UTF_8))));
    }
}
