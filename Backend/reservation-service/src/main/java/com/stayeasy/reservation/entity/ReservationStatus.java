package com.stayeasy.reservation.entity;

import java.util.Set;

/**
 * Statuts d'une réservation et passages autorisés :
 * PENDING -> CONFIRMED (propriétaire ou paiement), REJECTED (refus du propriétaire) ou CANCELLED (voyageur, paiement expiré) ;
 * CONFIRMED -> CANCELLED. REJECTED et CANCELLED sont définitifs.
 */
public enum ReservationStatus {
    PENDING, CONFIRMED, REJECTED, CANCELLED;

    public boolean canMoveTo(ReservationStatus target) {
        return switch (this) {
            case PENDING -> Set.of(CONFIRMED, REJECTED, CANCELLED).contains(target);
            case CONFIRMED -> target == CANCELLED;
            case REJECTED, CANCELLED -> false;
        };
    }
}
