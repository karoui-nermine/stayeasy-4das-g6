package com.stayeasy.colocation.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Réservation lue dans reservation-service. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReservationDto {
    private Long id;
    private String status;
}
