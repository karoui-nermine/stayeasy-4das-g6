package com.stayeasy.maintenance.service;

import com.stayeasy.maintenance.dto.SystemStatusResponse;
import com.stayeasy.maintenance.dto.SystemStatusResponse.RegisteredService;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Donne au frontend une vue de l'architecture, en réutilisant ce que les ateliers ont montré :
 *  - Eureka (atelier 1) : DiscoveryClient lit le registre que Maintenance a téléchargé d'Eureka
 *    (eureka.client.fetch-registry=true). C'est ce même registre qu'OpenFeign utilise
 *    pour trouver "accommodation".
 *  - Actuator (atelier 5) : HealthEndpoint donne le statut des composants "db" (MySQL)
 *    et "rabbit" (RabbitMQ), comme http://localhost:8083/actuator/health.
 */
@Service
public class SystemStatusService {

    private final DiscoveryClient discoveryClient;
    private final HealthEndpoint healthEndpoint;
    private final Environment environment;

    public SystemStatusService(DiscoveryClient discoveryClient, HealthEndpoint healthEndpoint,
                               Environment environment) {
        this.discoveryClient = discoveryClient;
        this.healthEndpoint = healthEndpoint;
        this.environment = environment;
    }

    public SystemStatusResponse getStatus() {
        List<RegisteredService> services = discoveryClient.getServices().stream()
                .sorted()
                .map(name -> new RegisteredService(name, discoveryClient.getInstances(name).stream()
                        .map(instance -> instance.getHost() + ":" + instance.getPort())
                        .toList()))
                .toList();
        return new SystemStatusResponse(servedBy(), health("db"), health("rabbit"), services, LocalDateTime.now());
    }

    /** Ex. "maintenance:8083" : le port réellement utilisé par CETTE instance. */
    private String servedBy() {
        String port = environment.getProperty("local.server.port", environment.getProperty("server.port", "?"));
        return environment.getProperty("spring.application.name", "maintenance") + ":" + port;
    }

    /** Statut Actuator d'un composant ("db", "rabbit") : UP, DOWN, ou UNKNOWN s'il n'existe pas. */
    private String health(String component) {
        HealthComponent health = healthEndpoint.healthForPath(component);
        return health == null ? "UNKNOWN" : health.getStatus().getCode();
    }
}
