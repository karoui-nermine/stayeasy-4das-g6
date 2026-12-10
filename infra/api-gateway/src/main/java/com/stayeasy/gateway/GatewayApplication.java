package com.stayeasy.gateway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
@EnableDiscoveryClient
@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] a) {
        SpringApplication.run(GatewayApplication.class, a);
    }

    @Bean
    public RouteLocator gatewayRoutes(RouteLocatorBuilder builder) {
        return builder.routes()

                .route("accomodation", r -> r.path("/accomodation/**")
                        .uri("lb://accomodation"))
                .build();
    }
}