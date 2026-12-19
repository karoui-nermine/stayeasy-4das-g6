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
                .route("accommodation", r -> r.path("/api/accommodations", "/api/accommodations/**",
                                "/api/rooms", "/api/rooms/**")
                        .uri("lb://accommodation"))
                .route("accommodation-hebergements", r -> r.path("/api/hebergements", "/api/hebergements/**")
                        .filters(f -> f.rewritePath("/api/hebergements(?<segment>/?.*)",
                                "/api/accommodations${segment}"))
                        .uri("lb://accommodation"))
                .route("accommodation-chambres", r -> r.path("/api/chambres", "/api/chambres/**")
                        .filters(f -> f.rewritePath("/api/chambres(?<segment>/?.*)",
                                "/api/rooms${segment}"))
                        .uri("lb://accommodation"))
                .route("reservation", r -> r.path("/api/reservations", "/api/reservations/**")
                        .uri("lb://reservation"))
                .route("maintenance", r -> r.path("/api/maintenances", "/api/maintenances/**")
                        .uri("lb://maintenance"))
                .route("maintenance-interventions", r -> r.path("/api/interventions", "/api/interventions/**")
                        .filters(f -> f.rewritePath("/api/interventions(?<segment>/?.*)",
                                "/api/maintenances${segment}"))
                        .uri("lb://maintenance"))
                .route("colocation", r -> r.path("/api/v1/**")
                        .uri("lb://colocation"))
                .route("facturation", r -> r.path("/api/paiements", "/api/paiements/**",
                                "/api/invoices", "/api/invoices/**")
                        .uri("lb://facturation"))
                .route("notification", r -> r.path("/api/notifications", "/api/notifications/**",
                                "/api/modeles", "/api/modeles/**")
                        .uri("lb://notification-service"))
                .route("user", r -> r.path("/api/users", "/api/users/**")
                        .uri("lb://user"))
                .route("user-auth", r -> r.path("/api/auth/**")
                        .uri("lb://user"))
                .build();
    }
}