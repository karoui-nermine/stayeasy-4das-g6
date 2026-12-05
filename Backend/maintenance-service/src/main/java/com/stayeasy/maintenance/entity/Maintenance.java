package com.stayeasy.maintenance.entity;

import com.stayeasy.maintenance.enums.MaintenancePriority;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Une demande de maintenance = une ligne de la table "maintenance" dans MySQL.
 * Hibernate crée/complète la table tout seul (spring.jpa.hibernate.ddl-auto=update).
 */
@Entity
@Table(name = "maintenance")
@Getter
@Setter
@NoArgsConstructor
public class Maintenance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // AUTO_INCREMENT dans MySQL
    private Long id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING) // on enregistre "PLOMBERIE" et non 0, 1, 2...
    @Column(nullable = false, length = 20)
    private MaintenanceType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MaintenanceStatus status = MaintenanceStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MaintenancePriority priority = MaintenancePriority.MEDIUM;

    /** Identifiant de la chambre dans le microservice Accommodation (vérifié par OpenFeign). */
    @Column(nullable = false)
    private Long roomId;

    /** Utilisateur qui a signalé le problème (c'est lui que Notification prévient). */
    @Column(nullable = false)
    private String reporterId;

    private String assignedTechnicianId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime reportDate;

    private LocalDateTime updatedAt;

    private LocalDateTime completedAt;

    /** true si la mise à jour du statut de la chambre chez Accommodation a échoué. */
    @Column(nullable = false)
    private Boolean roomSyncPending = false;

    /** Appelé automatiquement par JPA juste avant le premier INSERT. */
    @PrePersist
    void onCreate() {
        reportDate = LocalDateTime.now();
        updatedAt = reportDate;
    }

    /** Appelé automatiquement par JPA juste avant chaque UPDATE. */
    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
