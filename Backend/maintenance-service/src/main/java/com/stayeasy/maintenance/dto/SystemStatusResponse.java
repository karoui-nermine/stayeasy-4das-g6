package com.stayeasy.maintenance.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * État de l'architecture vu par le microservice Maintenance (GET /api/maintenances/system).
 * Le frontend s'en sert pour afficher les pastilles vertes / rouges des services.
 *
 *  - servedBy : l'instance qui a répondu (ex. "maintenance:8083"). Avec 2 instances
 *               (8083 et 8093), la valeur alterne : c'est le load balancing de la Gateway.
 *  - database / rabbitmq : statut Actuator des composants "db" et "rabbit" (UP / DOWN).
 *  - eureka : les services inscrits dans Eureka, avec l'adresse de chaque instance.
 */
public record SystemStatusResponse(
        String servedBy,
        String database,
        String rabbitmq,
        List<RegisteredService> eureka,
        LocalDateTime checkedAt) {

    /** Un service inscrit dans Eureka (ex. "accommodation" -> ["127.0.0.1:8081"]). */
    public record RegisteredService(String name, List<String> instances) {
    }
}
