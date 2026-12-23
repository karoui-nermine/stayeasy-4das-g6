package com.stayeasy.maintenance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * Point d'entrée du microservice Maintenance.
 *  - @EnableDiscoveryClient : le service est un CLIENT Eureka (il s'enregistre au démarrage
 *    sous le nom "maintenance"). Facultative avec les versions récentes de Spring Cloud,
 *    on la garde comme dans l'atelier pour rendre le rôle explicite.
 *  - @EnableFeignClients : active les clients OpenFeign (AccommodationClient, scénario 1).
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
public class MaintenanceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MaintenanceApplication.class, args);
    }
}
