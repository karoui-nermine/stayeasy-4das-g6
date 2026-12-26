package com.stayeasy.notification.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

public class UserClientConfiguration {

    @Bean
    RequestInterceptor internalServiceTokenInterceptor(
            @Value("${clients.user.internal-token:}") String internalApiToken) {
        return request -> {
            if (internalApiToken.isBlank()) {
                throw new IllegalStateException("INTERNAL_API_TOKEN is required for Notification-to-User calls");
            }
            request.header("X-Internal-Service-Token", internalApiToken);
        };
    }
}
