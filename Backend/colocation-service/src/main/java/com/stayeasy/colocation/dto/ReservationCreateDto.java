package com.stayeasy.colocation.dto;

import java.time.LocalDate;

/** Demande envoyée à reservation-service pour une chambre du groupe. */
public record ReservationCreateDto(Long roomId, String guestId, String guestName, LocalDate checkIn, LocalDate checkOut) {
}
