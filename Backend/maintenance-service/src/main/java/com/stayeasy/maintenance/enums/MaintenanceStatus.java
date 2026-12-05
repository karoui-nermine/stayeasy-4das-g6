package com.stayeasy.maintenance.enums;

/**
 * Statut (cycle de vie) d'une demande de maintenance.
 *
 * <pre>
 *   PENDING ──► IN_PROGRESS ──► COMPLETED
 *      │             │
 *      └─────────────┴────────► CANCELLED
 * </pre>
 */
public enum MaintenanceStatus {
    /** Demande signalée, en attente de traitement. */
    PENDING,
    /** Un technicien est en train d'intervenir. */
    IN_PROGRESS,
    /** Intervention terminée. */
    COMPLETED,
    /** Demande annulée. */
    CANCELLED;

    /** Une demande terminée ou annulée est "clôturée" : on ne peut plus la modifier. */
    public boolean isClosed() {
        return this == COMPLETED || this == CANCELLED;
    }

    /** Règles de passage d'un statut à un autre (voir le schéma ci-dessus). */
    public boolean canMoveTo(MaintenanceStatus target) {
        return switch (this) {
            case PENDING -> target == IN_PROGRESS || target == CANCELLED;
            case IN_PROGRESS -> target == COMPLETED || target == CANCELLED;
            case COMPLETED, CANCELLED -> false;
        };
    }
}
