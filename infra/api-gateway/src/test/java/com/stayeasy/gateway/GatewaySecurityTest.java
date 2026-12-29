package com.stayeasy.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/** Sans jeton : 401. Mauvais rôle : 403. Bon rôle : la requête part vers le service (503 ici, aucun n'est démarré). */
@SpringBootTest(properties = {"eureka.client.enabled=false", "spring.cloud.discovery.enabled=false"})
@AutoConfigureWebTestClient
class GatewaySecurityTest {

    @Autowired
    private WebTestClient web;

    @Test
    void withoutTokenIsRefused() {
        web.get().uri("/api/notifications").exchange().expectStatus().isUnauthorized();
        web.get().uri("/api/reservations").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void wrongRoleIsForbidden() {
        as("VOYAGEUR_ETUDIANT").delete().uri("/api/accommodations/1").exchange().expectStatus().isForbidden();
        as("VOYAGEUR_ETUDIANT").put().uri("/api/notifications/1").exchange().expectStatus().isForbidden();
        as("EQUIPE_TECHNIQUE").get().uri("/api/invoices").exchange().expectStatus().isForbidden();
    }

    @Test
    void rightRoleReachesTheService() {
        as("PROPRIETAIRE").delete().uri("/api/accommodations/1").exchange().expectStatus().isEqualTo(503);
        as("ADMIN").put().uri("/api/notifications/1").exchange().expectStatus().isEqualTo(503);
    }

    /** Adresse connue mais service arrêté : 503 et non 500. */
    @Test
    void stoppedServiceGivesAClearMessage() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/rooms"));
        new ServiceUnavailableHandler().handle(exchange, new ConnectException("Connection refused")).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("momentanément arrêté");

        as("PROPRIETAIRE").delete().uri("/api/accommodations/1").exchange().expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.message").isNotEmpty();
    }

    @Test
    void documentationIsReadableWithoutToken() {
        web.get().uri("/v3/api-docs/swagger-config").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.urls.length()").isEqualTo(OpenApiRoutes.SERVICES.size());
        web.get().uri("/notification/v3/api-docs").exchange().expectStatus().isEqualTo(503);
    }

    private WebTestClient as(String role) {
        return web.mutateWith(mockJwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
