package com.stayeasy.notification.config;

import com.stayeasy.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Données de démonstration : rejoue un scénario métier complet pour les comptes Keycloak de test
 * (voyageur, proprio, tech). Chaque événement produit une notification par destinataire concerné,
 * avec un message différent selon le rôle. Idempotent grâce à la déduplication par eventId.
 * Désactivable avec notification.demo-data.enabled=false.
 */
@Component
@ConditionalOnProperty(name = "notification.demo-data.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataLoader {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    private static final String CLIENT = "voyageur";
    private static final String OWNER = "proprio";
    private static final String TECH = "tech";

    private final NotificationService service;

    public DemoDataLoader(NotificationService service) {
        this.service = service;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void load() {
        List<Object[]> scenario = List.of(
                new Object[]{"reservation.confirmed", Map.of("eventId", "demo-res-101", "reservationId", 101, "roomId", 7,
                        "guestId", CLIENT, "ownerId", OWNER)},
                new Object[]{"payment.completed", Map.of("eventId", "demo-pay-101", "reservationId", 101, "amount", 540,
                        "guestId", CLIENT, "ownerId", OWNER)},
                new Object[]{"maintenance.created", Map.of("eventId", "demo-mnt-12-created", "maintenanceId", 12, "roomId", 7,
                        "priority", "HAUTE", "reportedBy", CLIENT, "ownerId", OWNER, "technicianId", TECH)},
                new Object[]{"maintenance.assigned", Map.of("eventId", "demo-mnt-12-assigned", "maintenanceId", 12, "roomId", 7,
                        "ownerId", OWNER, "technicianId", TECH)},
                new Object[]{"maintenance.completed", Map.of("eventId", "demo-mnt-12-completed", "maintenanceId", 12, "roomId", 7,
                        "guestId", CLIENT, "ownerId", OWNER, "technicianId", TECH)},
                new Object[]{"colocation.joined", Map.of("eventId", "demo-coloc-3", "title", "Nature Escape à Aïn Draham",
                        "userId", CLIENT, "ownerId", OWNER)},
                new Object[]{"reservation.cancelled", Map.of("eventId", "demo-res-98", "reservationId", 98, "roomId", 3,
                        "guestId", CLIENT, "ownerId", OWNER)}
        );
        try {
            for (Object[] e : scenario) {
                @SuppressWarnings("unchecked")
                Map<String, Object> payload = new HashMap<>((Map<String, Object>) e[1]);
                payload.put("channel", "IN_APP");
                service.handleEvent((String) e[0], payload);
            }
            log.info("Données de démonstration prêtes pour {}, {} et {}", CLIENT, OWNER, TECH);
        } catch (Exception ex) {
            log.warn("Données de démonstration non chargées : {}", ex.getMessage());
        }
    }
}
