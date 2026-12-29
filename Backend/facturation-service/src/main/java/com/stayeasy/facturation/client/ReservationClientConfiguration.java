package com.stayeasy.facturation.client;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Transmet le jeton de la personne connectée à reservation-service (sans @Configuration : réservé à ce client). */
public class ReservationClientConfiguration {

    @Bean
    RequestInterceptor userToken() {
        return request -> {
            if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token) {
                request.header("Authorization", "Bearer " + token.getToken().getTokenValue());
            }
        };
    }
}
