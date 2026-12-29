package com.stayeasy.reservation.client;

import com.stayeasy.reservation.security.CurrentUser;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;

/** Transmet le jeton de la personne connectée à facturation-service (sans @Configuration : réservé à ce client). */
public class InvoiceClientConfiguration {

    @Bean
    RequestInterceptor userToken() {
        return request -> {
            String bearer = CurrentUser.bearer();
            if (bearer != null) request.header("Authorization", bearer);
        };
    }
}
