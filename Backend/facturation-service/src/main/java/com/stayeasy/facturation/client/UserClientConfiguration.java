package com.stayeasy.facturation.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/** Ajoute le jeton interne aux appels vers user-service (sans @Configuration : réservé à ce client). */
public class UserClientConfiguration {

    @Bean
    RequestInterceptor internalServiceToken(@Value("${clients.user.internal-token:}") String token) {
        return request -> {
            if (!token.isBlank()) request.header("X-Internal-Service-Token", token);
        };
    }
}
