package com.stayeasy.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableDiscoveryClient
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }

    @Bean
    public RouteLocator gatewayRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("accommodation", r -> r.path("/api/hebergements/**", "/api/chambres/**")
                        .uri("lb://accommodation"))
                .route("reservation", r -> r.path("/api/reservations/**")
                        .uri("lb://reservation"))
                .route("maintenance", r -> r.path("/api/interventions/**")
                        .uri("lb://maintenance"))
                .route("colocation", r -> r.path("/api/v1/**")
                        .uri("lb://colocation"))
                .route("facturation", r -> r.path("/api/paiements/**", "/api/invoices/**")
                        .uri("lb://facturation"))
                .route("notification", r -> r.path("/api/notifications/**", "/api/modeles/**")
                        .uri("lb://notification"))
                .route("user", r -> r.path("/api/users/**")
                        .uri("lb://user"))
                .build();
    }
}