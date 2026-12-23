package com.stayeasy.maintenance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Demande de maintenance ENRICHIE avec sa chambre (GET /api/maintenances/{id}/details).
 * - maintenance : lue dans NOTRE base (maintenance_db)
 * - room        : demandée à Accommodation par OpenFeign (elle n'est pas stockée chez nous)
 */
@Data
@AllArgsConstructor
public class MaintenanceDetailsResponse {
    private MaintenanceResponse maintenance;
    private RoomDto room;
}
