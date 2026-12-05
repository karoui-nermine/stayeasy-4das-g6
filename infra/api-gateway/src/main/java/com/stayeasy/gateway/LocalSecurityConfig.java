package com.stayeasy.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Securite en mode LOCAL uniquement (profil "local" = tests sur le PC, sans Docker ni Keycloak).
 * Toutes les requetes sont acceptees pour pouvoir tester avec Postman sans jeton.
 * Sans le profil "local" (Docker), c'est SecurityConfig (Keycloak + roles) qui s'applique.
 */
@Configuration
@EnableWebFluxSecurity
@Profile("local")
public class LocalSecurityConfig {

    @Bean
    SecurityWebFilterChain localChain(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(a -> a.anyExchange().permitAll())
                .build();
    }
}
