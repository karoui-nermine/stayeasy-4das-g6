package com.stayeasy.maintenance.dto;

import java.util.Map;

/**
 * Chiffres clés affichés en haut de la page Maintenance du frontend Angular
 * (GET /api/maintenances/stats).
 *
 * Exemple de JSON :
 * {
 *   "total": 12,
 *   "byStatus":   { "PENDING": 3, "IN_PROGRESS": 2, "COMPLETED": 6, "CANCELLED": 1 },
 *   "byType":     { "PLOMBERIE": 5, "ELECTRICITE": 2, ... },
 *   "byPriority": { "LOW": 2, "MEDIUM": 7, "HIGH": 3 },
 *   "roomsToSync": 0,
 *   "averageResolutionMinutes": 42
 * }
 *
 * Toutes les valeurs des enums sont présentes (même à 0) : le frontend n'a pas à gérer les absents.
 * averageResolutionMinutes vaut null tant qu'aucune intervention n'est terminée.
 */
public record MaintenanceStatsResponse(
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byType,
        Map<String, Long> byPriority,
        long roomsToSync,
        Long averageResolutionMinutes) {
}
