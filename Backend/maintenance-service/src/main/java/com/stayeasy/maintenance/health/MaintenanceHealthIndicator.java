package com.stayeasy.maintenance.health;

import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.repository.MaintenanceRepository;
import org.springframework.boot.actuate.health.AbstractHealthIndicator;
import org.springframework.boot.actuate.health.Health;
import org.springframework.stereotype.Component;

/**
 * HealthIndicator PERSONNALISÉ (atelier Observabilité avec Spring Boot Actuator).
 *
 * Il ajoute le composant "maintenance" dans http://localhost:8083/actuator/health :
 *   "maintenance": { "status": "UP", "details": { "demandesEnAttente": 2, ... } }
 *
 * Le nom du composant vient du nom de la classe sans "HealthIndicator".
 * Si la lecture de la base échoue, AbstractHealthIndicator passe le composant DOWN :
 * le statut global devient DOWN et, grâce à eureka.client.healthcheck.enabled=true,
 * l'instance MAINTENANCE passe DOWN dans le dashboard Eureka.
 */
@Component
public class MaintenanceHealthIndicator extends AbstractHealthIndicator {

    private final MaintenanceRepository repository;

    public MaintenanceHealthIndicator(MaintenanceRepository repository) {
        this.repository = repository;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        builder.up()
                .withDetail("demandesEnAttente", repository.countByStatus(MaintenanceStatus.PENDING))
                .withDetail("interventionsEnCours", repository.countByStatus(MaintenanceStatus.IN_PROGRESS))
                .withDetail("chambresASynchroniser", repository.countByRoomSyncPendingTrue());
    }
}
