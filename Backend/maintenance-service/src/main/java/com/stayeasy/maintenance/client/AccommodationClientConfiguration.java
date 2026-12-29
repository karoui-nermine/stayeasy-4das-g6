package com.stayeasy.maintenance.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/** Ajoute le jeton interne aux appels vers accommodation-service (sans @Configuration : réservé à ce client). */
public class AccommodationClientConfiguration {

    @Bean
    RequestInterceptor internalServiceToken(@Value("${clients.accommodation.internal-token:}") String token) {
        return request -> {
            if (!token.isBlank()) request.header("X-Internal-Service-Token", token);
        };
    }
}
