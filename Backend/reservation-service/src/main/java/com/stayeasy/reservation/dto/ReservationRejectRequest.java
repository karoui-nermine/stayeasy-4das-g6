package com.stayeasy.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Refus d'une demande par le propriétaire : la raison est obligatoire et envoyée au voyageur. */
@Data
public class ReservationRejectRequest {
    @NotBlank(message = "la raison du refus est obligatoire")
    @Size(max = 250, message = "250 caractères maximum")
    private String reason;
}
