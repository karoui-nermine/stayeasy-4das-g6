package com.stayeasy.maintenance.producer;

import com.stayeasy.maintenance.entity.Maintenance;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Contenu du message envoyé dans RabbitMQ (converti en JSON).
 * Exemple :
 * { "eventId": "...", "eventType": "maintenance.created", "maintenanceId": 1,
 *   "roomId": 1, "userId": "user-01", "maintenanceType": "PLOMBERIE", ... }
 *
 * Les enums sont envoyés en texte : Notification n'a pas besoin de connaître nos classes.
 */
@Data
@NoArgsConstructor
public class MaintenanceEvent {

    private String eventId;
    private String eventType;
    private String occurredAt;
    private Long maintenanceId;
    private String title;
    private String maintenanceType;
    private String status;
    private String priority;
    private Long roomId;
    /** Le demandeur : Notification l'utilise pour savoir QUI prévenir. */
    private String userId;
    private String technicianId;
    /** Propriétaire de l'hébergement, prévenu lui aussi (null si Accommodation ne répond pas). */
    private String ownerId;

    public static MaintenanceEvent from(Maintenance m, String eventType) {
        MaintenanceEvent e = new MaintenanceEvent();
        e.setEventId(UUID.randomUUID().toString());
        e.setEventType(eventType);
        e.setOccurredAt(LocalDateTime.now().toString());
        e.setMaintenanceId(m.getId());
        e.setTitle(m.getTitle());
        e.setMaintenanceType(m.getType().name());
        e.setStatus(m.getStatus().name());
        e.setPriority(m.getPriority().name());
        e.setRoomId(m.getRoomId());
        e.setUserId(m.getReporterId());
        e.setTechnicianId(m.getAssignedTechnicianId());
        return e;
    }
}
