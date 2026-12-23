package com.stayeasy.maintenance.repository;

import com.stayeasy.maintenance.entity.Maintenance;
import com.stayeasy.maintenance.enums.MaintenanceStatus;
import com.stayeasy.maintenance.enums.MaintenanceType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * Accès à la table "maintenance".
 * JpaRepository fournit déjà : save, findById, findAll, delete, existsById...
 * Les méthodes ci-dessous sont "dérivées du nom" : Spring Data écrit le SQL tout seul.
 *   findByStatus(PENDING)  ->  SELECT * FROM maintenance WHERE status = 'PENDING'
 */
public interface MaintenanceRepository extends JpaRepository<Maintenance, Long> {

    List<Maintenance> findByStatus(MaintenanceStatus status);

    List<Maintenance> findByType(MaintenanceType type);

    List<Maintenance> findByStatusAndType(MaintenanceStatus status, MaintenanceType type);

    /** Pour l'indicateur de santé (Actuator) : SELECT COUNT(*) ... WHERE status = ? */
    long countByStatus(MaintenanceStatus status);

    /** Demandes dont le statut de chambre n'a pas pu être envoyé à Accommodation. */
    long countByRoomSyncPendingTrue();

    /**
     * Une AUTRE demande (id différent) est-elle encore ouverte sur cette chambre ?
     *   SELECT COUNT(*) > 0 ... WHERE room_id = ? AND status IN (?, ?) AND id <> ?
     */
    boolean existsByRoomIdAndStatusInAndIdNot(Long roomId, Collection<MaintenanceStatus> statuses, Long id);
}
