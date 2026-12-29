package com.stayeasy.reservation.dto;

/**
 * Vérification d'une demande avant la réponse du propriétaire.
 * problem est vide quand la demande peut être acceptée, sinon il explique pourquoi elle ne peut pas l'être.
 */
public record ReservationAvailability(boolean datesValid, boolean roomAvailable, boolean datesFree, String problem) {
}
